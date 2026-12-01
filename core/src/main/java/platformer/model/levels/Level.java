package platformer.model.levels;

import platformer.debug.logger.Logger;
import platformer.debug.logger.Message;
import platformer.model.entities.Direction;
import platformer.model.entities.enemies.Enemy;
import platformer.model.entities.enemies.EnemyFactory;
import platformer.model.entities.enemies.EnemyType;
import platformer.model.gameObjects.GameObject;
import platformer.model.gameObjects.ObjType;
import platformer.model.gameObjects.npc.Npc;
import platformer.model.gameObjects.npc.NpcType;
import platformer.model.gameObjects.objects.Container;
import platformer.model.gameObjects.objects.*;
import platformer.model.gameObjects.objects.traps.*;
import platformer.model.levels.info.RoomData;
import platformer.physics.CollisionDetector;

import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.util.*;
import java.util.List;

import static platformer.constants.Constants.*;

/**
 * Runtime representation of a room constructed from a unified {@link RoomData} JSON definition.
 */
@SuppressWarnings("FieldCanBeLocal")
public class Level {

    private final RoomData roomData;
    private final String tilesetName;
    private int[][] lvlData;
    private int[][] fgLvlData;
    private boolean initialized = false;

    // Runtime entities & objects
    private final Map<EnemyType, List<Enemy>> enemiesMap = new HashMap<>();
    private final Map<ObjType, List<GameObject>> objectsMap = new HashMap<>();
    private final List<Trigger> triggers = new ArrayList<>();
    private final Map<LvlTriggerType, List<Point>> spawnPoints = new HashMap<>();

    // Runtime decorations
    private final List<PlacedDecoration> decorations = new ArrayList<>();
    private final Map<Integer, List<PlacedDecoration>> decorationsByLayer = new HashMap<>();
    private List<PlacedDecoration>[][] decorationsAtTile;
    private final Set<PlacedDecoration> activeBentDecorations = new HashSet<>();

    // Dimensions & Camera bounds
    private int levelTilesWidth, levelTilesHeight;
    private int xMaxTilesOffset, xMaxLevelOffset;
    private int yMaxTilesOffset, yMaxLevelOffset;

    public Level(RoomData roomData) {
        this.roomData = roomData;
        this.tilesetName = roomData.getEffectiveTileset();
        init();
        setOffset();
    }

    @SuppressWarnings("unchecked")
    private void init() {
        int w = Math.max(1, roomData.getWidth());
        int h = Math.max(1, roomData.getHeight());

        this.lvlData = new int[w][h];
        this.fgLvlData = new int[w][h];
        this.decorationsAtTile = new List[w][h];

        for (int x = 0; x < w; x++) {
            Arrays.fill(this.lvlData[x], EMPTY_TILE);
            Arrays.fill(this.fgLvlData[x], EMPTY_TILE);
        }

        int[][] jsonTiles = roomData.getTiles();
        if (jsonTiles != null) {
            for (int y = 0; y < Math.min(h, jsonTiles.length); y++) {
                int[] row = jsonTiles[y];
                if (row == null) continue;
                for (int x = 0; x < Math.min(w, row.length); x++) {
                    this.lvlData[x][y] = row[x];
                }
            }
        }

        if (roomData.getForegroundTiles() != null) {
            for (RoomData.ForegroundTile fg : roomData.getForegroundTiles()) {
                if (fg.getX() >= 0 && fg.getX() < w && fg.getY() >= 0 && fg.getY() < h) {
                    this.fgLvlData[fg.getX()][fg.getY()] = fg.getId();
                }
            }
        }

        buildDecorations(w, h);
        gatherData();
    }

    private void buildDecorations(int w, int h) {
        decorations.clear();
        decorationsByLayer.clear();
        if (roomData.getDecorations() == null) return;

        for (RoomData.DecorationPlacement dp : roomData.getDecorations()) {
            if (dp == null || dp.getId() == null) continue;
            PlacedDecoration placed = new PlacedDecoration(dp, tilesetName);
            decorations.add(placed);
            decorationsByLayer.computeIfAbsent(dp.getLayer(), k -> new ArrayList<>()).add(placed);

            if (dp.getX() >= 0 && dp.getX() < w && dp.getY() >= 0 && dp.getY() < h) {
                if (decorationsAtTile[dp.getX()][dp.getY()] == null) {
                    decorationsAtTile[dp.getX()][dp.getY()] = new ArrayList<>(2);
                }
                decorationsAtTile[dp.getX()][dp.getY()].add(placed);
            }
        }
    }

    /**
     * Re-instantiates all enemies, interactive objects, pooled fluids, NPCs, and spatial triggers from {@link RoomData}.
     */
    public void gatherData() {
        int w = Math.max(1, roomData.getWidth());
        int h = Math.max(1, roomData.getHeight());
        boolean[][] waterGrid = new boolean[w][h];
        boolean[][] lavaGrid = new boolean[w][h];
        reset();

        // Enemies
        if (roomData.getEnemies() != null) {
            for (RoomData.EnemyPlacement ep : roomData.getEnemies()) {
                if (ep == null || ep.getType() == null) continue;
                try {
                    EnemyType type = EnemyType.valueOf(ep.getType().toUpperCase());
                    Enemy enemy = EnemyFactory.create(type, ep.getX() * TILES_SIZE, (ep.getY() - 1) * TILES_SIZE);
                    if (enemy != null) addEnemy(enemy);
                } catch (IllegalArgumentException e) {
                    Logger.getInstance().notify("Unknown enemy type in room JSON: " + ep.getType(), Message.WARNING);
                }
            }
        }

        // Objects & Fluids
        if (roomData.getObjects() != null) {
            for (RoomData.ObjectPlacement op : roomData.getObjects()) {
                if (op == null || op.getType() == null) continue;
                try {
                    ObjType objType = ObjType.valueOf(op.getType().toUpperCase());
                    spawnObject(op, objType, waterGrid, lavaGrid, w, h);
                } catch (IllegalArgumentException e) {
                    Logger.getInstance().notify("Unknown object type in room JSON: " + op.getType(), Message.WARNING);
                }
            }
        }

        // NPCs
        if (roomData.getNpcs() != null) {
            for (RoomData.NpcPlacement np : roomData.getNpcs()) {
                if (np == null || np.getType() == null) continue;
                try {
                    NpcType npcType = NpcType.valueOf(np.getType().toUpperCase());
                    int px = np.getX() * TILES_SIZE;
                    int py = np.getY() * TILES_SIZE;
                    Npc npc = new Npc(ObjType.NPC, px, py, npcType);
                    if (Boolean.TRUE.equals(np.getSnapToGround())) {
                        double groundY = CollisionDetector.getGroundY(px, py, lvlData);
                        npc.getHitBox().x = px;
                        npc.getHitBox().y = groundY - npc.getHitBox().height;
                    }
                    if (np.getDirection() != null && !np.getDirection().isBlank()) {
                        try {
                            npc.setDirection(Direction.valueOf(np.getDirection().toUpperCase()));
                        } catch (IllegalArgumentException ignored) {}
                    }
                    npc.setSpawnConditions(np.getRequiredFlag(), np.getExcludeFlag(), np.getExcludeQuestActive());
                    addGameObject(npc);
                } catch (IllegalArgumentException e) {
                    Logger.getInstance().notify("Unknown NPC type in room JSON: " + np.getType(), Message.WARNING);
                }
            }
        }

        // Triggers & Spawns
        if (roomData.getTriggers() != null) {
            for (RoomData.TriggerPlacement tp : roomData.getTriggers()) {
                if (tp == null || tp.getType() == null) continue;
                try {
                    LvlTriggerType type = LvlTriggerType.valueOf(tp.getType().toUpperCase());
                    int worldX = tp.getX() * TILES_SIZE;
                    int worldY = tp.getY() * TILES_SIZE;
                    if (type.name().startsWith("SPAWN")) {
                        spawnPoints.computeIfAbsent(type, k -> new ArrayList<>()).add(new Point(worldX, worldY));
                    }
                    else {
                        triggers.add(new Trigger(new Rectangle2D.Double(worldX, worldY, TILES_SIZE, TILES_SIZE), type));
                    }
                } catch (IllegalArgumentException e) {
                    Logger.getInstance().notify("Unknown trigger type in room JSON: " + tp.getType(), Message.WARNING);
                }
            }
        }

        buildMergedWaterPools(waterGrid, w, h);
        buildMergedLavaPools(lavaGrid, w, h);
        this.initialized = true;
    }

    private void spawnObject(RoomData.ObjectPlacement op, ObjType objType, boolean[][] waterGrid, boolean[][] lavaGrid, int w, int h) {
        int i = op.getX();
        int j = op.getY();
        GameObject created = null;

        switch (objType) {
            case HEAL_POTION, STAMINA_POTION -> created = new Potion(objType, (int) ((i + 0.5) * TILES_SIZE), j * TILES_SIZE);
            case BOX, BARREL -> created = new Container(objType, i * TILES_SIZE, j * TILES_SIZE);
            case ARROW_TRAP_LEFT, ARROW_TRAP_RIGHT -> created = new ArrowLauncher(objType, i * TILES_SIZE, j * TILES_SIZE);
            case SHOP -> created = new Shop(objType, i * TILES_SIZE, j * TILES_SIZE);
            case BLOCKER -> created = new Blocker(objType, (int) ((i - 1.75) * TILES_SIZE), (j - 1) * TILES_SIZE);
            case SAVE_TOTEM -> created = new SaveTotem(objType, i * TILES_SIZE, j * TILES_SIZE);
            case SMASH_TRAP -> created = new SmashTrap(objType, i * TILES_SIZE, j * TILES_SIZE);
            case CANDLE -> created = new Candle(objType, i * TILES_SIZE, j * TILES_SIZE);
            case TABLE -> created = new Table(objType, i * TILES_SIZE, (j + 1) * TILES_SIZE);
            case BOARD -> {
                Board board = new Board(objType, i * TILES_SIZE, j * TILES_SIZE);
                if (op.getDialogueId() != null) board.setDialogueKey(op.getDialogueId());
                if (op.getPromptLabel() != null) board.setPromptLabel(op.getPromptLabel());
                if (op.getInvisible() != null) board.setInvisible(op.getInvisible());
                created = board;
            }
            case LAVA -> {
                if (i >= 0 && i < w && j >= 0 && j < h) lavaGrid[i][j] = true;
            }
            case BRICK -> created = new Brick(objType, i * TILES_SIZE, j * TILES_SIZE);
            case JUMP_PAD -> created = new JumpPad(objType, i * TILES_SIZE, j * TILES_SIZE);
            case SPIKE_UP, SPIKE_DOWN, SPIKE_LEFT, SPIKE_RIGHT -> created = new Spike(objType, i * TILES_SIZE, j * TILES_SIZE);
            case HERB -> created = new Herb(ObjType.HERB, i * TILES_SIZE, j * TILES_SIZE);
            case DOOR -> {
                String dest = (op.getDestination() != null && !op.getDestination().isBlank()) ? op.getDestination() : "exit";
                created = new Door(ObjType.DOOR, i * TILES_SIZE, j * TILES_SIZE, dest);
            }
            case WATER -> {
                if (i >= 0 && i < w && j >= 0 && j < h) waterGrid[i][j] = true;
            }
            case CRUMBLING_PLATFORM -> created = new CrumblingPlatform(i * TILES_SIZE, j * TILES_SIZE);
            case PENDULUM_TRAP -> created = new PendulumTrap(i * TILES_SIZE, j * TILES_SIZE);
            case SPORE_TRAP -> created = new SporeTrap(i * TILES_SIZE, j * TILES_SIZE);
            case SAW_TRAP -> created = new SawTrap(i * TILES_SIZE, j * TILES_SIZE);
            case WOOD_BARRICADE, BRIAR_BARRICADE -> created = new Barricade(objType, i * TILES_SIZE, (j + 1) * TILES_SIZE);
            default -> {}
        }

        if (created != null) {
            created.setSpawnConditions(op.getRequiredFlag(), op.getExcludeFlag(), op.getExcludeQuestActive());
            addGameObject(created);
        }
    }

    private void addGameObject(GameObject gameObject) {
        ObjType type = gameObject.getObjType();
        objectsMap.computeIfAbsent(type, k -> new ArrayList<>()).add(gameObject);
    }

    private void addEnemy(Enemy enemy) {
        EnemyType type = enemy.getEnemyType();
        enemiesMap.computeIfAbsent(type, k -> new ArrayList<>()).add(enemy);
    }

    // Fluids
    private void buildMergedWaterPools(boolean[][] waterGrid, int width, int height) {
        boolean[][] visited = new boolean[width][height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (!waterGrid[x][y] || visited[x][y]) continue;

                int spanW = 1;
                while (x + spanW < width && waterGrid[x + spanW][y] && !visited[x + spanW][y]) {
                    spanW++;
                }

                int spanH = 1;
                outer:
                while (y + spanH < height) {
                    for (int k = 0; k < spanW; k++) {
                        if (!waterGrid[x + k][y + spanH] || visited[x + k][y + spanH]) {
                            break outer;
                        }
                    }
                    spanH++;
                }

                for (int dy = 0; dy < spanH; dy++) {
                    for (int dx = 0; dx < spanW; dx++) {
                        visited[x + dx][y + dy] = true;
                    }
                }
                addGameObject(new Water(x * TILES_SIZE, y * TILES_SIZE, spanW, spanH));
            }
        }
    }

    private void buildMergedLavaPools(boolean[][] lavaGrid, int width, int height) {
        boolean[][] visited = new boolean[width][height];
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (!lavaGrid[x][y] || visited[x][y]) continue;

                List<Point> component = new ArrayList<>();
                ArrayDeque<Point> queue = new ArrayDeque<>();
                visited[x][y] = true;
                queue.add(new Point(x, y));

                int minX = x, maxX = x, minY = y, maxY = y;
                while (!queue.isEmpty()) {
                    Point p = queue.poll();
                    component.add(p);
                    if (p.x < minX) minX = p.x;
                    if (p.x > maxX) maxX = p.x;
                    if (p.y < minY) minY = p.y;
                    if (p.y > maxY) maxY = p.y;

                    for (int[] d : dirs) {
                        int nx = p.x + d[0];
                        int ny = p.y + d[1];
                        if (nx >= 0 && nx < width && ny >= 0 && ny < height && lavaGrid[nx][ny] && !visited[nx][ny]) {
                            visited[nx][ny] = true;
                            queue.add(new Point(nx, ny));
                        }
                    }
                }

                int spanW = maxX - minX + 1;
                int spanH = maxY - minY + 1;
                boolean[][] mask = new boolean[spanW][spanH];
                for (Point p : component) {
                    mask[p.x - minX][p.y - minY] = true;
                }
                addGameObject(new Lava(minX * TILES_SIZE, minY * TILES_SIZE, mask, lvlData));
            }
        }
    }

    // Decoration Bending
    public void registerActiveBend(PlacedDecoration deco, double bend) {
        deco.setBend(bend);
        if (bend != 0.0) {
            activeBentDecorations.add(deco);
        }
    }

    public void decayUnusedBends(Set<PlacedDecoration> activelyPushed) {
        activeBentDecorations.removeIf(deco -> {
            if (activelyPushed.contains(deco)) return false;
            double decayed = deco.getBend() * 0.93;
            if (Math.abs(decayed) < 0.004) {
                deco.setBend(0.0);
                return true;
            }
            deco.setBend(decayed);
            return false;
        });
    }

    // Offset & Reset
    public void setOffset() {
        this.levelTilesWidth = Math.max(1, roomData.getWidth());
        this.xMaxTilesOffset = levelTilesWidth - TILES_WIDTH;
        this.xMaxLevelOffset = xMaxTilesOffset * TILES_SIZE;
        this.levelTilesHeight = Math.max(1, roomData.getHeight());
        this.yMaxTilesOffset = levelTilesHeight - TILES_HEIGHT;
        this.yMaxLevelOffset = yMaxTilesOffset * TILES_SIZE;
    }

    private void reset() {
        enemiesMap.clear();
        objectsMap.clear();
        triggers.clear();
        spawnPoints.clear();
        activeBentDecorations.clear();
        for (PlacedDecoration deco : decorations) {
            deco.resetState();
        }
    }

    // Getters
    public int getSpriteIndex(int x, int y) {
        return lvlData[x][y];
    }

    public int getFgSpriteIndex(int x, int y) {
        return fgLvlData[x][y];
    }

    public int[][] getLvlData() {
        return lvlData;
    }

    public int[][] getFgLvlData() {
        return fgLvlData;
    }

    public RoomData getRoomData() {
        return roomData;
    }

    public String getTilesetName() {
        return tilesetName;
    }

    public List<PlacedDecoration> getDecorations() {
        return Collections.unmodifiableList(decorations);
    }

    public List<PlacedDecoration> getDecorationsForLayer(int layer) {
        return decorationsByLayer.getOrDefault(layer, Collections.emptyList());
    }

    public List<PlacedDecoration> getDecorationsAt(int tileX, int tileY) {
        if (tileX < 0 || tileY < 0 || tileX >= decorationsAtTile.length || tileY >= decorationsAtTile[0].length) {
            return Collections.emptyList();
        }
        List<PlacedDecoration> list = decorationsAtTile[tileX][tileY];
        return list != null ? list : Collections.emptyList();
    }

    public int getXMaxLevelOffset() {
        return xMaxLevelOffset;
    }

    public int getYMaxLevelOffset() {
        return yMaxLevelOffset;
    }

    public int getLevelTilesWidth() {
        return levelTilesWidth;
    }

    public int getLevelTilesHeight() {
        return levelTilesHeight;
    }

    /**
     * Finds the SaveTotem object in this level and returns the ground spawn position for the player.
     * Falls back to SPAWN_A if no SaveTotem object is present in the room.
     */
    public Point getSaveTotemSpawnPoint() {
        List<GameObject> totems = objectsMap.get(ObjType.SAVE_TOTEM);
        if (totems != null && !totems.isEmpty()) {
            GameObject totem = totems.get(0);
            int spawnX = (int) totem.getHitBox().x;
            double groundY = CollisionDetector.getGroundY(totem.getHitBox().getCenterX(), totem.getHitBox().y, lvlData);
            int spawnY = (int) (groundY - PLAYER_HB_HEI - 1);
            return new Point(spawnX, spawnY);
        }
        return getPlayerSpawn(LvlTriggerType.SPAWN_A);
    }

    /**
     * Returns the spawn point for the player based on the given location.
     *
     * @param targetSpawn The trigger type representing the desired spawn location.
     * @return The spawn point for the player.
     */
    public Point getPlayerSpawn(LvlTriggerType targetSpawn) {
        return getPlayerSpawn(targetSpawn, null, null);
    }

    public Point getPlayerSpawn(LvlTriggerType targetSpawn, Integer hintTileX, Integer hintTileY) {
        List<Point> points = spawnPoints.get(targetSpawn);
        if (hintTileX != null && hintTileY != null) {
            Point hintWorld = new Point(hintTileX * TILES_SIZE, hintTileY * TILES_SIZE);
            if (points != null && !points.isEmpty()) {
                Point closest = points.get(0);
                double bestDist = closest.distance(hintWorld);
                for (Point p : points) {
                    double d = p.distance(hintWorld);
                    if (d < bestDist) {
                        bestDist = d;
                        closest = p;
                    }
                }
                if (bestDist <= 10 * TILES_SIZE) return closest;
            }
            return hintWorld;
        }

        if (points != null && !points.isEmpty()) {
            return points.get(0);
        }
        for (List<Point> anyList : spawnPoints.values()) {
            if (!anyList.isEmpty()) return anyList.get(0);
        }
        return new Point(5 * TILES_SIZE, 8 * TILES_SIZE);
    }

    public Map<EnemyType, List<Enemy>> getEnemiesMap() {
        return enemiesMap;
    }

    public Map<ObjType, List<GameObject>> getObjectsMap() {
        return objectsMap;
    }

    public List<Trigger> getTriggers() {
        return triggers;
    }

    public boolean isInitialized() {
        return initialized;
    }
}