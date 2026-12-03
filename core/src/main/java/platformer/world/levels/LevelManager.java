package platformer.world.levels;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import platformer.engine.animation.AssetManager;
import platformer.engine.core.GameContext;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.vfx.effects.particles.DustType;
import platformer.gameplay.entities.player.Player;
import platformer.gameplay.entities.player.PlayerAction;
import platformer.world.gameObjects.GameObject;
import platformer.world.gameObjects.ObjType;
import platformer.world.levels.info.RoomData;
import platformer.world.levels.metadata.*;
import platformer.world.levels.render.DecorationRenderer;
import platformer.shared.utils.ImageUtils;

import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.List;

import static platformer.shared.constants.Constants.*;
import static platformer.shared.constants.FilePaths.*;

/**
 * Manages loading, caching, and rendering of unified JSON rooms in the world graph.
 */
public class LevelManager {

    private static final int MAX_CACHED_LEVELS = 6;

    private GameContext context;
    private final LevelObjectManager levelObjectManager;
    private final DecorationRenderer decorationRenderer;
    private final BackgroundManager backgroundManager;

    private final Map<String, BufferedImage[]> tilesetSprites = new HashMap<>();
    private final Map<String, Map<String, DecorationMetadata>> decorationSets = new HashMap<>();
    private final Map<String, RoomData> roomDataCache = new HashMap<>();
    private final Map<String, Level> levels = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Level> eldest) {
            return size() > MAX_CACHED_LEVELS && eldest.getValue() != currentLevel;
        }
    };
    private WorldMapMetadata worldMap;

    private Level arenaLevel;
    private Level currentLevel;
    private String currentLevelId = "begin";
    private BufferedImage currentBackground;

    // Foliage interaction tracking
    private final Set<PlacedDecoration> touchedGrassDecos = new HashSet<>();

    public record TotemNode(int totemId, String levelId, String totemName) { }

    public LevelManager() {
        this.backgroundManager = new BackgroundManager();
        this.currentBackground = backgroundManager.getDefaultBackground();
        this.levelObjectManager = new LevelObjectManager();
        this.decorationRenderer = new DecorationRenderer(levelObjectManager);
        loadWorldMap();
        loadTilesets();
        loadDecorationSets();
        buildArenaLevels();
    }

    public void wire(GameContext context) {
        this.context = context;
        this.currentLevel = getOrLoadLevel(currentLevelId);
        loadBackground();
    }

    private void loadWorldMap() {
        try (InputStream is = AssetManager.getInstance().getResourceAsStream(WORLD_MAP_META)) {
            if (is != null) {
                try (InputStreamReader reader = new InputStreamReader(is, StandardCharsets.UTF_8)) {
                    this.worldMap = new Gson().fromJson(reader, WorldMapMetadata.class);
                    if (worldMap != null && worldMap.getStartLevel() != null) {
                        this.currentLevelId = worldMap.getStartLevel();
                    }
                }
            }
        } catch (Exception e) {
            Logger.getInstance().notify("Failed to load world_map.json: " + e.getMessage(), Message.ERROR);
        }
        if (this.worldMap == null) this.worldMap = new WorldMapMetadata();
    }

    /**
     * Lazily loads a level from {@code /levels/<levelId>.json} and caches it in the LRU map.
     */
    private Level getOrLoadLevel(String levelId) {
        if (levels.containsKey(levelId)) return levels.get(levelId);

        RoomData data = getRoomData(levelId);
        if (data == null) {
            Logger.getInstance().notify("Room JSON not found for ID: " + levelId, Message.WARNING);
            return null;
        }

        Level level = new Level(data);
        levels.put(levelId, level);
        return level;
    }

    private void loadTilesets() {
        try (InputStreamReader reader = new InputStreamReader(AssetManager.getInstance().getResourceAsStream(TILESET_META))) {
            Type listType = new TypeToken<List<TilesetMetadata>>() {}.getType();
            List<TilesetMetadata> tilesetMetadata = new Gson().fromJson(reader, listType);

            for (TilesetMetadata meta : tilesetMetadata) {
                BufferedImage img = ImageUtils.importImage(meta.getSpritePath(), -1, -1);
                if (img == null) continue;

                int targetTileSize = TILES_SIZE + 1;
                BufferedImage[] sprites = new BufferedImage[meta.getTileCount()];
                for (int i = 0; i < meta.getRows(); i++) {
                    for (int j = 0; j < meta.getColumns(); j++) {
                        int index = j * meta.getRows() + i;
                        if (index >= meta.getTileCount()) break;
                        BufferedImage sub = img.getSubimage(i * meta.getTileSizeInSprite(), j * meta.getTileSizeInSprite(), meta.getTileSizeInSprite(), meta.getTileSizeInSprite());
                        sprites[index] = ImageUtils.resizeImage(sub, targetTileSize, targetTileSize);
                    }
                }
                tilesetSprites.put(meta.getName(), sprites);
            }
        } catch (Exception e) {
            Logger.getInstance().notify("Failed to load tilesets from JSON: " + e.getMessage(), Message.ERROR);
        }
    }

    private void loadDecorationSets() {
        try (InputStreamReader reader = new InputStreamReader(AssetManager.getInstance().getResourceAsStream(DECORATION_META))) {
            Type type = new TypeToken<Map<String, List<DecorationMetadata>>>() {}.getType();
            Map<String, List<DecorationMetadata>> loadedSets = new Gson().fromJson(reader, type);

            for (Map.Entry<String, List<DecorationMetadata>> entry : loadedSets.entrySet()) {
                Map<String, DecorationMetadata> decoMap = new HashMap<>();
                for (DecorationMetadata meta : entry.getValue()) {
                    if (meta.getId() != null) decoMap.put(meta.getId(), meta);
                }
                decorationSets.put(entry.getKey(), decoMap);
            }
        } catch (Exception e) {
            Logger.getInstance().notify("Failed to load decoration sets from JSON: " + e.getMessage(), Message.ERROR);
        }
    }

    /**
     * This method builds the arena levels.
     * It loads the arena level image and creates a new Level object for it.
     */
    private void buildArenaLevels() {
        RoomData arenaData = getRoomData("levelarena1");
        if (arenaData != null) {
            arenaLevel = new Level(arenaData);
        }
    }

    // Level Flow
    private String resolveEffectiveFileId(String levelId) {
        if (context != null && context.getWorldMemoryManager() != null) {
            if (context.getWorldMemoryManager().hasFlag("RESTORED_" + levelId)) {
                return levelId + "_restored";
            }
        }
        return levelId;
    }

    private void loadLevel() {
        String effectiveId = resolveEffectiveFileId(currentLevelId);
        Level newLevel = getOrLoadLevel(effectiveId);
        if (newLevel == null) {
            if (context.getGameState() != null) context.getGameState().getGame().startMenuState();
            return;
        }
        this.currentLevel = newLevel;
        context.getWorldMemoryManager().onRoomEntered(currentLevelId, newLevel);
        loadBackground();
    }

    /**
     * Transitions to the specified target level ID in the world graph.
     */
    public void loadLevelById(String targetLevelId) {
        Level next = getOrLoadLevel(resolveEffectiveFileId(targetLevelId));
        if (next == null) context.getGameState().getGame().startMenuState();
        else {
            this.currentLevelId = targetLevelId;
            loadLevel();
        }
    }

    /**
     * Resolves the exit transition rule for the current room given a trigger type and tile coordinates.
     */
    public RoomExitMetadata resolveExit(LvlTriggerType triggerType, int tileX, int tileY) {
        if (worldMap == null || worldMap.getRooms() == null) return null;
        RoomNodeMetadata node = worldMap.getRooms().get(currentLevelId);
        if (node == null) return null;
        return node.findExit(triggerType, tileX, tileY);
    }

    /**
     * Returns the minimap top-left coordinates (mapX, mapY) for a level ID if configured in world_map.json.
     */
    public Point getConfiguredMinimapPosition(String levelId) {
        if (worldMap == null || worldMap.getRooms() == null) return null;
        RoomNodeMetadata node = worldMap.getRooms().get(levelId);
        if (node != null && node.getMapX() != null && node.getMapY() != null) {
            return new Point(node.getMapX(), node.getMapY());
        }
        return null;
    }

    private void loadBackground() {
        RoomData data = getCurrentRoomData();
        if (data != null && data.getBackgroundId() != null) {
            boolean scaleToViewport = !"Invisible".equalsIgnoreCase(data.getEffectiveTileset());
            this.currentBackground = backgroundManager.getBackground(data.getBackgroundId(), scaleToViewport);
        } else {
            this.currentBackground = backgroundManager.getDefaultBackground();
        }
    }

    public void switchToArena() {
        if (arenaLevel != null) {
            this.currentLevel = arenaLevel;
            loadBackground();
        }
        else Logger.getInstance().notify("Arena level is not loaded!", Message.ERROR);
    }

    public void setInteriorLevel(Level interiorLevel) {
        this.currentLevel = interiorLevel;
        loadBackground();
    }

    public void restoreMainMap() {
        String effectiveId = resolveEffectiveFileId(currentLevelId);
        this.currentLevel = getOrLoadLevel(effectiveId);
        loadBackground();
    }

    /**
     * Hot-swaps the current room to its restored variant during a fade-to-black cutscene, loading all newly placed objects, NPCs, and metadata.
     */
    public void reloadCurrentLevelVariant() {
        String effectiveId = resolveEffectiveFileId(currentLevelId);
        Level variantLevel = getOrLoadLevel(effectiveId);
        if (variantLevel == null) return;

        this.currentLevel = variantLevel;
        loadBackground();

        context.getPlayer().loadLvlData(variantLevel.getLvlData());
        context.getEnemyManager().loadEnemies(variantLevel);
        context.getObjectManager().loadObjects(variantLevel);
        context.getSpellManager().initBossSpells();
        context.getCamera().updateLevelBounds(variantLevel);
        context.getDecorationEffectManager().rebuildForCurrentLevel();

        RoomData data = variantLevel.getRoomData();
        boolean particles = data.getAmbientParticlesEnabled() == null || data.getAmbientParticlesEnabled();
        context.getEffectManager().setAmbientEffectsActive(particles);
        if (context.getWeatherManager() != null) {
            context.getWeatherManager().onRoomChanged(data, false, false);
        }
    }

    public void checkDecorationCut(Rectangle2D.Double attackBox) {
        Level level = currentLevel;
        if (level == null) return;

        int startX = Math.max(0, (int) (attackBox.x / TILES_SIZE) - 2);
        int endX = Math.min(level.getLevelTilesWidth() - 1, (int) ((attackBox.x + attackBox.width) / TILES_SIZE) + 2);
        int startY = Math.max(0, (int) (attackBox.y / TILES_SIZE) - 2);
        int endY = Math.min(level.getLevelTilesHeight() - 1, (int) ((attackBox.y + attackBox.height) / TILES_SIZE) + 2);

        for (int i = startX; i <= endX; i++) {
            for (int j = startY; j <= endY; j++) {
                List<PlacedDecoration> list = level.getDecorationsAt(i, j);
                if (list.isEmpty()) continue;

                for (PlacedDecoration deco : list) {
                    if (deco.isCut()) continue;
                    DecorationMetadata decoMeta = getDecorationMetadata(deco.getResolvedTileset(), deco.getId());
                    if (decoMeta == null || !decoMeta.isCuttable()) continue;

                    int offsetX = (int) (decoMeta.getXOffset() / 2.0 * SCALE) + (int) (deco.getOffsetX() / 2.0 * SCALE);
                    int offsetY = (int) (decoMeta.getYOffset() / 2.0 * SCALE) + (int) (deco.getOffsetY() / 2.0 * SCALE);
                    int decoWid = (int) (decoMeta.getWid() / 2.0 * SCALE), decoHei = (int) (decoMeta.getHei() / 2.0 * SCALE);
                    Rectangle2D.Double decoBounds = new Rectangle2D.Double((TILES_SIZE * i) + offsetX, (TILES_SIZE * j) + offsetY, decoWid, decoHei);
                    if (attackBox.intersects(decoBounds)) {
                        deco.setCut(true);
                        int slashDir = context.getPlayer() != null ? context.getPlayer().getFlipSign() : 0;
                        context.getEffectManager().spawnDustParticles(decoBounds.getCenterX(), decoBounds.getCenterY(), 14, DustType.HERB_CUT, slashDir, null);
                    }
                }
            }
        }
    }

    /**
     * Updates interactive grass bending and spawns rustle particles when the player moves through foliage.
     */
    public void updateGrassInteraction(Player player) {
        Level level = currentLevel;
        if (level == null || player == null) return;

        Rectangle2D.Double pBox = player.getHitBox();
        boolean isMoving = Math.abs(player.getHorizontalSpeed()) > 0.1;
        boolean isDashing = player.checkAction(PlayerAction.DASH);
        int startX = Math.max(0, (int) (pBox.x / TILES_SIZE) - 1);
        int endX = Math.min(level.getLevelTilesWidth() - 1, (int) ((pBox.x + pBox.width) / TILES_SIZE) + 1);
        int startY = Math.max(0, (int) (pBox.y / TILES_SIZE) - 1);
        int endY = Math.min(level.getLevelTilesHeight() - 1, (int) ((pBox.y + pBox.height) / TILES_SIZE) + 1);

        Set<PlacedDecoration> currentlyIntersecting = new HashSet<>();
        Set<PlacedDecoration> activelyPushed = new HashSet<>();

        for (int i = startX; i <= endX; i++) {
            for (int j = startY; j <= endY; j++) {
                List<PlacedDecoration> list = level.getDecorationsAt(i, j);
                if (list.isEmpty()) continue;

                for (PlacedDecoration deco : list) {
                    if (deco.isCut()) continue;
                    DecorationMetadata decoMeta = getDecorationMetadata(deco.getResolvedTileset(), deco.getId());
                    if (decoMeta == null || decoMeta.getSway() == null) continue;
                    String sway = decoMeta.getSway().toUpperCase();
                    if (!sway.equals("BOTTOM") && !sway.equals("BOTTOM_CURTAIN") && !sway.equals("BOTTOM_SLOW") && !sway.equals("TOP_FRINGE") && !sway.equals("TOP_FRINGE_CURTAIN")) continue;

                    int offsetX = (int) (decoMeta.getXOffset() / 2.0 * SCALE) + (int) (deco.getOffsetX() / 2.0 * SCALE);
                    int offsetY = (int) (decoMeta.getYOffset() / 2.0 * SCALE) + (int) (deco.getOffsetY() / 2.0 * SCALE);
                    int decoWid = (int) (decoMeta.getWid() / 2.0 * SCALE);
                    int decoHei = (int) (decoMeta.getHei() / 2.0 * SCALE);
                    Rectangle2D.Double decoBounds = new Rectangle2D.Double((TILES_SIZE * i) + offsetX, (TILES_SIZE * j) + offsetY, decoWid, decoHei);

                    if (pBox.intersects(decoBounds)) {
                        currentlyIntersecting.add(deco);
                        if (isMoving) {
                            activelyPushed.add(deco);
                            double heightFactor = Math.min(1.0, (double) TILES_SIZE / Math.max(1, decoHei));
                            double maxBend = (isDashing ? 0.32 : 0.20) * heightFactor;
                            double targetBend = -player.getFlipSign() * maxBend;

                            double currentBend = deco.getBend();
                            double smoothedBend = currentBend + (targetBend - currentBend) * 0.08;
                            level.registerActiveBend(deco, smoothedBend);
                            if (!touchedGrassDecos.contains(deco) && decoMeta.isCuttable()) {
                                int leafCount = isDashing ? 4 : 2;
                                context.getEffectManager().spawnDustParticles(decoBounds.getCenterX(), decoBounds.getCenterY(), leafCount, DustType.HERB_CUT, player.getFlipSign(), null);
                            }
                        }
                    }
                }
            }
        }

        level.decayUnusedBends(activelyPushed);
        touchedGrassDecos.clear();
        touchedGrassDecos.addAll(currentlyIntersecting);
    }

    public void updateDecorationSway() {
        float wind = 0.12f;
        if (context != null) {
            if (isInArena() && context.getRainManager() != null) {
                wind = Math.min(1.0f, (float) Math.max(0.25, context.getRainManager().getStormIntensity() / 2.6));
            }
            else if (context.getWeatherManager() != null) {
                wind = context.getWeatherManager().getWindIntensity();
            }
        }
        decorationRenderer.updateSway(wind);
    }

    // Render
    private void renderDeco(Graphics g, int xLevelOffset, int yLevelOffset, int layer) {
        boolean useLively = context.getWorldMemoryManager() != null && context.getWorldMemoryManager().hasFlag("RESTORED_" + currentLevelId);
        decorationRenderer.renderLayer(g, currentLevel, decorationSets, xLevelOffset, yLevelOffset, layer, useLively);
    }

    private void renderTerrain(Graphics g, int xLevelOffset, int yLevelOffset, boolean behind) {
        Level level = currentLevel;
        String resolvedTileset = BiomeManager.getInstance().resolveTileset(level.getRoomData());
        if ("Invisible".equalsIgnoreCase(resolvedTileset)) return;

        BufferedImage[] currentTileset = tilesetSprites.get(resolvedTileset);
        if (currentTileset == null) {
            currentTileset = tilesetSprites.get(level.getTilesetName());
        }
        if (currentTileset == null) return;

        int xStart = Math.max(0, xLevelOffset / TILES_SIZE);
        int xEnd = Math.min(level.getLevelTilesWidth(), (xLevelOffset + GAME_WIDTH) / TILES_SIZE + 1);
        int yStart = Math.max(0, yLevelOffset / TILES_SIZE);
        int yEnd = Math.min(level.getLevelTilesHeight(), (yLevelOffset + GAME_HEIGHT) / TILES_SIZE + 1);

        for (int i = xStart; i < xEnd; i++) {
            for (int j = yStart; j < yEnd; j++) {
                int tileIndex = behind ? level.getSpriteIndex(i, j) : level.getFgSpriteIndex(i, j);
                if (tileIndex < 0 || tileIndex >= currentTileset.length) continue;
                int x = TILES_SIZE * i - xLevelOffset;
                int y = TILES_SIZE * j - yLevelOffset;
                g.drawImage(currentTileset[tileIndex], x, y, null);
            }
        }
    }

    /**
     * This method is responsible for rendering the game level.
     * It renders the decorations, terrain, and particles of the level.
     * The rendering order is carefully managed to ensure correct layering of the game elements.
     * <p>
     * The rendering process is as follows:
     * 1. Render the first decoration layer. This includes any background elements that should appear behind all other game elements.
     * 2. Render the second decoration layer. This includes any elements that should appear behind the terrain but in front of the first decoration layer.
     * 3. Draw a green ambient layer over the entire game area. This gives the game a greenish tint.
     * 4. Render the third decoration layer. This includes any elements that should appear in front of the terrain but behind the player and enemies.
     * 5. Render the terrain layer that is behind the player and enemies. This includes any ground, walls, or other static elements that the player and enemies can interact with.
     * 6. Render the fourth decoration layer. This includes any elements that should appear in front of the player and enemies but behind the particles.
     * 7. Render the terrain layer that is in front of the player and enemies. This includes any ground, walls, or other static elements that the player and enemies can interact with.
     * 8. Render the particles. These are small, dynamic elements that add visual interest to the game, such as sparks or dust.
     *
     * @param g The Graphics object used for rendering. This is a standard Java Graphics object that provides methods for drawing onto the screen.
     * @param xLevelOffset The horizontal offset of the level. This is used for scrolling the level horizontally when the player moves.
     * @param yLevelOffset The vertical offset of the level. This is used for scrolling the level vertically when the player jumps or falls.
     */
    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        renderBackgroundLayers(g, xLevelOffset, yLevelOffset);
        renderForegroundTerrain(g, xLevelOffset, yLevelOffset);
    }

    public void renderBackgroundLayers(Graphics g, int xLevelOffset, int yLevelOffset) {
        renderDeco(g, xLevelOffset, yLevelOffset, 0);
        renderDeco(g, xLevelOffset, yLevelOffset, 1);
        if (context.getInteriorManager() == null || !context.getInteriorManager().isInterior()) {
            Color tint = BiomeManager.getInstance().resolveAmbientTint(getCurrentRoomData());
            if (tint != null) {
                g.setColor(tint);
                g.fillRect(0, 0, GAME_WIDTH, GAME_HEIGHT);
            }
        }
        renderDeco(g, xLevelOffset, yLevelOffset, 2);
    }

    public void renderForegroundTerrain(Graphics g, int xLevelOffset, int yLevelOffset) {
        renderTerrain(g, xLevelOffset, yLevelOffset, true);
        renderDeco(g, xLevelOffset, yLevelOffset, 4);
        renderTerrain(g, xLevelOffset, yLevelOffset, false);
    }

    public Level getCurrentLevel() {
        return currentLevel;
    }

    // Spawns & Totems
    public List<TotemNode> getUnlockedTotemNodes() {
        List<TotemNode> result = new ArrayList<>();
        if (worldMap == null || worldMap.getRooms() == null || context == null) return result;

        for (Map.Entry<String, RoomNodeMetadata> entry : worldMap.getRooms().entrySet()) {
            RoomNodeMetadata node = entry.getValue();
            if (node.getTotemId() != null && context.getWorldMemoryManager().isTotemUnlocked(node.getTotemId())) {
                String name = (node.getTotemName() != null && !node.getTotemName().isEmpty()) ? node.getTotemName() : entry.getKey();
                result.add(new TotemNode(node.getTotemId(), entry.getKey(), name));
            }
        }
        result.sort(Comparator.comparingInt(TotemNode::totemId));
        return result;
    }

    public String getLevelIdForTotem(int totemId) {
        if (totemId < 0 || worldMap == null || worldMap.getRooms() == null) return null;
        for (Map.Entry<String, RoomNodeMetadata> entry : worldMap.getRooms().entrySet()) {
            Integer id = entry.getValue().getTotemId();
            if (id != null && id == totemId) {
                return entry.getKey();
            }
        }
        return null;
    }

    public int getTotemIdForLevel(String levelId) {
        if (worldMap == null || worldMap.getRooms() == null || levelId == null) return -1;
        RoomNodeMetadata node = worldMap.getRooms().get(levelId);
        if (node != null && node.getTotemId() != null) {
            Level effectiveLevel = getOrLoadLevel(resolveEffectiveFileId(levelId));
            if (effectiveLevel != null) {
                List<GameObject> totems = effectiveLevel.getObjectsMap().get(ObjType.SAVE_TOTEM);
                if (totems != null && !totems.isEmpty()) {
                    return node.getTotemId();
                }
            }
        }
        return -1;
    }

    public Point getTotemSpawnPoint(int totemId) {
        if (totemId >= 0) {
            String levelId = getLevelIdForTotem(totemId);
            if (levelId != null) {
                String effectiveId = resolveEffectiveFileId(levelId);
                Level lvl = getOrLoadLevel(effectiveId);
                if (lvl != null) {
                    List<GameObject> totems = lvl.getObjectsMap().get(ObjType.SAVE_TOTEM);
                    if ((totems == null || totems.isEmpty()) && !effectiveId.endsWith("_restored")) {
                        Level restoredVariant = getOrLoadLevel(levelId + "_restored");
                        if (restoredVariant != null) {
                            lvl = restoredVariant;
                        }
                    }
                    return lvl.getSaveTotemSpawnPoint();
                }
            }
        }

        String startId = (worldMap != null && worldMap.getStartLevel() != null) ? worldMap.getStartLevel() : "begin";
        Level startLevel = getOrLoadLevel(resolveEffectiveFileId(startId));
        if (startLevel != null) {
            return startLevel.getPlayerSpawn(LvlTriggerType.SPAWN_B);
        }
        return new Point(5 * TILES_SIZE, 10 * TILES_SIZE);
    }

    /**
     * Loads the correct level based on a saved totem ID from the player's account.
     *
     * @param spawnId The totem ID stored in the player's account (-1 for a fresh save).
     */
    public void loadSavePoint(int spawnId) {
        String targetLevelId = getLevelIdForTotem(spawnId);
        if (targetLevelId != null) {
            this.currentLevelId = targetLevelId;
            loadLevel();
            return;
        }

        this.currentLevelId = (worldMap != null && worldMap.getStartLevel() != null) ? worldMap.getStartLevel() : "begin";
        loadLevel();
    }

    public void resetAllCachedLevels() {
        for (Level level : levels.values()) {
            level.gatherData();
        }
    }

    /**
     * Pushes an outward radial wind bend through all swayable grass, bushes, and flowers within radiusPx.
     */
    public void triggerFoliageShockwave(double worldX, double worldY, double radiusPx, double strength) {
        Level level = currentLevel;
        if (level == null || radiusPx <= 0) return;

        int minTx = Math.max(0, (int) ((worldX - radiusPx) / TILES_SIZE) - 1);
        int maxTx = Math.min(level.getLevelTilesWidth() - 1, (int) ((worldX + radiusPx) / TILES_SIZE) + 1);
        int minTy = Math.max(0, (int) ((worldY - radiusPx) / TILES_SIZE) - 1);
        int maxTy = Math.min(level.getLevelTilesHeight() - 1, (int) ((worldY + radiusPx) / TILES_SIZE) + 1);

        for (int tx = minTx; tx <= maxTx; tx++) {
            for (int ty = minTy; ty <= maxTy; ty++) {
                List<PlacedDecoration> list = level.getDecorationsAt(tx, ty);
                if (list.isEmpty()) continue;

                for (PlacedDecoration deco : list) {
                    if (deco.isCut()) continue;
                    DecorationMetadata meta = getDecorationMetadata(deco.getResolvedTileset(), deco.getId());
                    if (meta == null || meta.getSway() == null) continue;

                    double decoCenterX = (tx + 0.5) * TILES_SIZE;
                    double decoCenterY = (ty + 0.5) * TILES_SIZE;
                    double dx = decoCenterX - worldX;
                    double dy = decoCenterY - worldY;
                    double dist = Math.hypot(dx, dy);
                    if (dist > radiusPx) continue;

                    double falloff = 1.0 - (dist / radiusPx);
                    double dir = (Math.abs(dx) < 2.0) ? (Math.random() < 0.5 ? -1.0 : 1.0) : Math.signum(dx);
                    double heightFactor = Math.min(1.0, (double) TILES_SIZE / Math.max(1.0, (meta.getHei() / 2.0) * SCALE));
                    double impulse = dir * strength * falloff * heightFactor;

                    double newBend = Math.max(-0.42, Math.min(0.42, deco.getBend() + impulse));
                    level.registerActiveBend(deco, newBend);
                }
            }
        }
    }

    // Loader
    /**
     * Pre-warms all decoration images and spatial transforms for the currently active level.
     */
    public void prewarmCurrentLevelDecorations() {
        if (currentLevel == null) return;
        boolean useLively = context != null && context.getWorldMemoryManager() != null && context.getWorldMemoryManager().hasFlag("RESTORED_" + currentLevelId);
        decorationRenderer.prewarmLevel(currentLevel, decorationSets, useLively);
    }

    // Getters
    public DecorationMetadata getDecorationMetadata(String tilesetName, String decorationId) {
        Map<String, DecorationMetadata> set = decorationSets.get(tilesetName);
        return (set != null && decorationId != null) ? set.get(decorationId) : null;
    }

    public RoomData getRoomData(String levelId) {
        if (levelId == null) return null;
        return roomDataCache.computeIfAbsent(levelId, RoomData::load);
    }

    public RoomData getCurrentRoomData() {
        return currentLevel != null ? currentLevel.getRoomData() : null;
    }

    public Level getLevel(String levelId) {
        return levels.get(levelId);
    }

    public String getCurrentLevelId() {
        return currentLevelId;
    }

    public BufferedImage getCurrentBackground() {
        return currentBackground;
    }

    public boolean isInArena() {
        return currentLevel == arenaLevel;
    }

    public WorldMapMetadata getWorldMap() {
        return worldMap;
    }
}