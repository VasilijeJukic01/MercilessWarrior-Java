package platformer.vfx.effects.decorations;

import com.google.gson.Gson;
import lombok.Getter;
import platformer.engine.animation.AssetManager;
import platformer.engine.core.GameContext;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.vfx.effects.TimeCycleManager;
import platformer.vfx.effects.weather.WeatherManager;
import platformer.gameplay.entities.player.Player;
import platformer.gameplay.entities.player.PlayerAction;
import platformer.world.gameObjects.GameObject;
import platformer.world.gameObjects.objects.Candle;
import platformer.world.gameObjects.objects.SaveTotem;
import platformer.world.gameObjects.objects.Shop;
import platformer.world.gameObjects.objects.Table;
import platformer.world.levels.Level;
import platformer.world.levels.PlacedDecoration;
import platformer.world.levels.metadata.DecorationMetadata;
import platformer.engine.physics.CollisionDetector;
import platformer.shared.utils.ImageUtils;

import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.List;

import static platformer.shared.constants.Constants.*;
import static platformer.shared.constants.FilePaths.WILDLIFE_SPRITES_PATH;

/**
 * Simulates procedural pixel-art forest wildlife, vine water drips, and bioluminescent forest spores.
 */
public class ForestWildlifeSimulator {

    private static final int F_IDLE = 0, F_PECK = 1, F_HOP = 2, F_FLY_UP = 3, F_FLY_DOWN = 4;

    @Getter
    private static class WildlifeSpriteConfig {
        private List<BirdSpeciesDef> birds = Collections.emptyList();
        private List<ButterflyDef> butterflies = Collections.emptyList();
        private MothDef moths;
    }

    @Getter
    private static class BirdSpeciesDef {
        private String id;
        private boolean nightCrow;
        private String featherColor = "#4BBED2";
        private Map<String, String> palette = Collections.emptyMap();
        private Map<String, String[]> frames = Collections.emptyMap();
    }

    @Getter
    private static class ButterflyDef {
        private Map<String, String> palette = Collections.emptyMap();
        private Map<String, String[]> frames = Collections.emptyMap();
    }

    @Getter
    private static class MothDef {
        private Map<String, String> palette = Collections.emptyMap();
        private Map<String, String[]> frames = Collections.emptyMap();
    }

    private static class PerchedBird {
        double perchX, perchY, x, y, vx, vy, hopTargetX;
        int facing, species, startleDelay, idleTimer, peckTicks, hopTicks, animTick, flyFrame, respawnTimer;
        boolean nightCrow, flying, away;
    }

    private static class DriftingFeather {
        double x, y, vx, vy, phase, phaseSpeed;
        int age, maxAge;
        Color color;
    }

    private static class Butterfly {
        double homeX, homeY, perchX, perchY, x, y, phase, speed, orbitRx, orbitRy, scatterVx, scatterVy;
        int variant, restTimer, scatterTimer, flapTick;
        boolean landingOnPetal, perchedOnPetal;
    }

    private static class LanternMoth {
        double anchorX, anchorY, phase, phaseSpeed, radiusX, radiusY, tilt;
        int flapTick;
    }

    private static class ShadowEyes {
        double worldX, worldY;
        Color eyeColor;
        boolean open;
        int stateTimer, blinkTick, spookCooldown;
    }

    private static class DistantFlockBird {
        double x, y, speedX, speedY, flapPhase;
        boolean isBat;
    }

    private static class VineDrip {
        double tipX, tipY, floorY, dropY, dropVy;
        int timer, splashTick;
        boolean falling, splashing;
    }

    private static class BioMote {
        double x, y, vx, vy, phase, size;
        int age, maxAge;
        Color color;
        boolean duskSeed;
    }

    private BufferedImage[][] birdSprites = new BufferedImage[0][0];
    private Color[] birdFeatherColors = new Color[0];
    private int crowSpeciesIndex = 0, daySpeciesCount = 1;
    private final int birdDrawW = scale(13), birdDrawH = scale(10);
    private BufferedImage[][] butterflySprites = new BufferedImage[0][0];
    private BufferedImage[] mothSprites = new BufferedImage[0];

    private final List<PerchedBird> birds = new ArrayList<>();
    private final List<DriftingFeather> feathers = new ArrayList<>();
    private final List<Butterfly> butterflies = new ArrayList<>();
    private final List<LanternMoth> moths = new ArrayList<>();
    private final List<ShadowEyes> shadowEyes = new ArrayList<>();
    private final List<DistantFlockBird> distantFlock = new ArrayList<>();
    private final List<VineDrip> vineDrips = new ArrayList<>();
    private final List<BioMote> motes = new ArrayList<>();

    private final Random rand = new Random();
    private int flockSpawnTimer = 400, footSporeTick = 0;
    private int levelPixelW = GAME_WIDTH, levelPixelH = GAME_HEIGHT;
    private boolean enabledForRoom = false;
    private float weatherRain = 0.0f;
    private float weatherWind = 0.0f;

    public ForestWildlifeSimulator() {
        loadSpritesFromJson();
    }

    private void loadSpritesFromJson() {
        try (InputStream is = AssetManager.getInstance().getResourceAsStream(WILDLIFE_SPRITES_PATH)) {
            if (is == null) return;
            try (InputStreamReader reader = new InputStreamReader(is, StandardCharsets.UTF_8)) {
                WildlifeSpriteConfig cfg = new Gson().fromJson(reader, WildlifeSpriteConfig.class);
                if (cfg == null) return;

                List<BirdSpeciesDef> birdDefs = cfg.getBirds();
                birdSprites = new BufferedImage[birdDefs.size()][5];
                birdFeatherColors = new Color[birdDefs.size()];
                daySpeciesCount = 0;

                for (int i = 0; i < birdDefs.size(); i++) {
                    BirdSpeciesDef def = birdDefs.get(i);
                    Map<Character, Color> pal = parsePalette(def.getPalette());
                    birdFeatherColors[i] = decodeHex(def.getFeatherColor(), Color.CYAN);
                    if (def.isNightCrow()) crowSpeciesIndex = i;
                    else daySpeciesCount++;

                    birdSprites[i][F_IDLE] = rasterizeGrid(def.getFrames().get("idle"), pal);
                    birdSprites[i][F_PECK] = rasterizeGrid(def.getFrames().get("peck"), pal);
                    birdSprites[i][F_HOP] = rasterizeGrid(def.getFrames().get("hop"), pal);
                    birdSprites[i][F_FLY_UP] = rasterizeGrid(def.getFrames().get("flyUp"), pal);
                    birdSprites[i][F_FLY_DOWN] = rasterizeGrid(def.getFrames().get("flyDown"), pal);
                }
                daySpeciesCount = Math.max(1, daySpeciesCount);

                List<ButterflyDef> bfDefs = cfg.getButterflies();
                butterflySprites = new BufferedImage[bfDefs.size()][3];
                for (int i = 0; i < bfDefs.size(); i++) {
                    ButterflyDef def = bfDefs.get(i);
                    Map<Character, Color> pal = parsePalette(def.getPalette());
                    butterflySprites[i][0] = rasterizeGrid(def.getFrames().get("open"), pal);
                    butterflySprites[i][1] = rasterizeGrid(def.getFrames().get("mid"), pal);
                    butterflySprites[i][2] = rasterizeGrid(def.getFrames().get("closed"), pal);
                }

                if (cfg.getMoths() != null) {
                    Map<Character, Color> pal = parsePalette(cfg.getMoths().getPalette());
                    mothSprites = new BufferedImage[]{
                            rasterizeGrid(cfg.getMoths().getFrames().get("open"), pal),
                            rasterizeGrid(cfg.getMoths().getFrames().get("closed"), pal)
                    };
                }
            }
        } catch (Exception e) {
            Logger.getInstance().notify("Failed to load wildlife_sprites.json: " + e.getMessage(), Message.ERROR);
        }
    }

    private Map<Character, Color> parsePalette(Map<String, String> raw) {
        Map<Character, Color> map = new HashMap<>();
        if (raw != null) {
            raw.forEach((k, v) -> {
                if (k != null && !k.isEmpty()) map.put(k.charAt(0), decodeHex(v, Color.WHITE));
            });
        }
        return map;
    }

    private Color decodeHex(String hex, Color fallback) {
        try {
            return (hex == null || hex.isBlank()) ? fallback : Color.decode(hex.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private BufferedImage rasterizeGrid(String[] rows, Map<Character, Color> palette) {
        if (rows == null || rows.length == 0) return ImageUtils.createCompatibleImage(1, 1);
        int h = rows.length, w = rows[0].length();
        BufferedImage img = ImageUtils.createCompatibleImage(w, h);
        for (int y = 0; y < h; y++) {
            String row = rows[y];
            for (int x = 0; x < Math.min(w, row.length()); x++) {
                Color col = palette.get(row.charAt(x));
                if (col != null) img.setRGB(x, y, col.getRGB());
            }
        }
        return img;
    }

    /**
     * Scans the current outdoor room and populates wildlife perches, butterflies, moths, vine drips, and forest spores.
     */
    public void rebuildForLevel(GameContext context) {
        reset();
        if (context == null || context.getLevelManager() == null || birdSprites.length == 0) return;
        if (context.getInteriorManager() != null && context.getInteriorManager().isInterior()) return;
        if (context.getLevelManager().isInArena()) return;

        Level level = context.getLevelManager().getCurrentLevel();
        if (level == null || (level.getRoomData() != null && level.getRoomData().isInteriorRoom())) return;

        enabledForRoom = true;
        int[][] lvlData = level.getLvlData();
        levelPixelW = level.getLevelTilesWidth() * TILES_SIZE;
        levelPixelH = level.getLevelTilesHeight() * TILES_SIZE;

        for (PlacedDecoration deco : level.getDecorations()) {
            DecorationMetadata meta = context.getLevelManager().getDecorationMetadata(deco.getResolvedTileset(), deco.getId());
            if (meta == null || meta.getId() == null) continue;

            String id = meta.getId().toUpperCase();
            double baseW = (meta.getWid() / 2.0) * SCALE * Math.abs(deco.getScaleX());
            double baseH = (meta.getHei() / 2.0) * SCALE * Math.abs(deco.getScaleY());
            double centerX = (deco.getX() * TILES_SIZE) + (meta.getXOffset() / 2.0) * SCALE + (deco.getOffsetX() / 2.0 * SCALE) + ((meta.getWid() / 2.0) * SCALE * 0.5);
            double centerY = (deco.getY() * TILES_SIZE) + (meta.getYOffset() / 2.0) * SCALE + (deco.getOffsetY() / 2.0 * SCALE) + ((meta.getHei() / 2.0) * SCALE * 0.5);
            double worldX = centerX - baseW * 0.5;
            double worldY = centerY - baseH * 0.5;
            int hash = Math.abs((deco.getX() * 73856093) ^ (deco.getY() * 19349663));

            if ((id.startsWith("FLOWERS") || id.startsWith("PLANT")) && butterflies.size() < 16 && butterflySprites.length > 0) {
                if ((hash % 100) < 38 && isOpenSkyTile(level, deco.getX(), deco.getY())) {
                    spawnButterfly(worldX + baseW * 0.5, worldY + baseH * 0.62, hash);
                }
            }

            if ((id.startsWith("VINES") || id.equals("MOSS1") || id.equals("MOSS2") || id.startsWith("HANGING")) && vineDrips.size() < 16) {
                if ((hash % 100) < 42) {
                    double tipX = worldX + baseW * 0.5;
                    double tipY = worldY + baseH * 0.88;
                    double floorY = CollisionDetector.getGroundY(tipX, tipY, lvlData);
                    if (floorY > tipY + TILES_SIZE * 1.2 && floorY < tipY + TILES_SIZE * 11) {
                        VineDrip vd = new VineDrip();
                        vd.tipX = tipX;
                        vd.tipY = tipY;
                        vd.floorY = floorY;
                        vd.timer = 40 + (hash % 240);
                        vineDrips.add(vd);
                    }
                }
            }

            if ((id.startsWith("LOG") || id.startsWith("BIG_STONE") || id.startsWith("ROCK") || id.startsWith("RUIN_")) && birds.size() < 14) {
                int tx = (int) ((worldX + baseW * 0.5) / TILES_SIZE);
                int floorTy = findGroundFloorTileY(lvlData, tx, Math.max(2, deco.getY()));
                if (floorTy != -1 && (hash % 100) < 55 && isValidOpenGroundPerch(level, context, tx, floorTy)) {
                    spawnPerchedBird(worldX + baseW * 0.5, floorTy * TILES_SIZE, (hash & 1) == 0);
                }
            }

            if ((id.startsWith("BUSH") || id.contains("HOLLOW") || id.contains("CAVITY")) && shadowEyes.size() < 10 && (hash % 100) < 32) {
                ShadowEyes eyes = new ShadowEyes();
                eyes.worldX = worldX + baseW * 0.5;
                eyes.worldY = worldY + baseH * 0.52;
                eyes.eyeColor = (hash % 3 == 0) ? new Color(75, 255, 235) : new Color(255, 180, 50);
                eyes.stateTimer = 80 + (hash % 240);
                shadowEyes.add(eyes);
            }
        }

        spawnLedgeBirds(level, context, lvlData);
        spawnLanternMoths(context);
        spawnDuskSeeds();
    }

    private int findGroundFloorTileY(int[][] lvlData, int tx, int startTy) {
        if (tx < 0 || tx >= lvlData.length) return -1;
        for (int ty = Math.max(1, startTy); ty <= Math.min(lvlData[0].length - 1, startTy + 6); ty++) {
            if (CollisionDetector.isTileSolid(tx, ty, lvlData) && !CollisionDetector.isTileSolid(tx, ty - 1, lvlData)) return ty;
        }
        return -1;
    }

    private boolean isValidOpenGroundPerch(Level level, GameContext context, int tx, int floorTy) {
        int[][] lvlData = level.getLvlData(), fgData = level.getFgLvlData();
        if (tx < 3 || tx >= lvlData.length - 3 || floorTy < 4 || floorTy >= lvlData[0].length - 1) return false;
        if (!CollisionDetector.isTileSolid(tx, floorTy, lvlData) || CollisionDetector.isTileSolid(tx, floorTy - 1, lvlData)) return false;

        boolean leftNeighborSolid = CollisionDetector.isTileSolid(tx - 1, floorTy, lvlData);
        boolean leftAboveEmpty = !CollisionDetector.isTileSolid(tx - 1, floorTy - 1, lvlData);
        boolean rightNeighborSolid = CollisionDetector.isTileSolid(tx + 1, floorTy, lvlData);
        boolean rightAboveEmpty = !CollisionDetector.isTileSolid(tx + 1, floorTy - 1, lvlData);

        boolean flatNeighbor = (leftNeighborSolid && leftAboveEmpty) || (rightNeighborSolid && rightAboveEmpty);
        if (!flatNeighbor) return false;

        for (int cy = floorTy - 1; cy >= Math.max(0, floorTy - 3); cy--) {
            if (CollisionDetector.isTileSolid(tx, cy, lvlData)) return false;
            if (fgData != null && fgData[tx][cy] != EMPTY_TILE) return false;
            if (hasCeilingOrBlackDecoAt(level, tx, cy)) return false;
        }
        if (hasCeilingOrBlackDecoAt(level, tx, floorTy)) return false;

        if (context.getObjectManager() != null) {
            Rectangle2D.Double box = new Rectangle2D.Double(tx * TILES_SIZE, (floorTy - 1) * TILES_SIZE, TILES_SIZE, TILES_SIZE);
            if (context.getObjectManager().isDangerous(box)) return false;
            for (GameObject obj : context.getObjectManager().getAllObjects()) {
                if (obj.isAlive() && obj.getHitBox() != null && obj.getHitBox().intersects(box)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean isOpenSkyTile(Level level, int tx, int ty) {
        int[][] fgData = level.getFgLvlData();
        if (fgData != null && tx >= 0 && tx < fgData.length && ty >= 0 && ty < fgData[0].length && fgData[tx][ty] != EMPTY_TILE) return false;
        return !hasCeilingOrBlackDecoAt(level, tx, ty);
    }

    private boolean hasCeilingOrBlackDecoAt(Level level, int tx, int ty) {
        for (PlacedDecoration d : level.getDecorationsAt(tx, ty)) {
            if (d.getId() == null) continue;
            String u = d.getId().toUpperCase();
            // TODO: Refactor hardcode
            if (u.equals("BLACK") || u.endsWith("_END") || u.equals("MOSS1") || u.equals("MOSS2") || u.equals("MOSS6") || u.equals("MOSS1_BIG") || u.startsWith("UNDER_GRASS") || u.startsWith("HANGING") || u.startsWith("ROOTS_HANGING")) {
                return true;
            }
        }
        return false;
    }

    private void spawnLedgeBirds(Level level, GameContext context, int[][] lvlData) {
        int cols = lvlData.length, rows = lvlData[0].length;
        for (int tx = 4; tx < cols - 4 && birds.size() < 16; tx += 5) {
            for (int ty = 4; ty < rows - 2; ty++) {
                if (CollisionDetector.isTileSolid(tx, ty, lvlData) && !CollisionDetector.isTileSolid(tx, ty - 1, lvlData)) {
                    if (!isValidOpenGroundPerch(level, context, tx, ty)) continue;
                    int hash = Math.abs((tx * 73856093) ^ (ty * 19349663));
                    if ((hash % 100) < 62) {
                        spawnPerchedBird((tx + 0.5) * TILES_SIZE, ty * TILES_SIZE, (hash & 1) == 0);
                    }
                    break;
                }
            }
        }
    }

    private void spawnPerchedBird(double wx, double wy, boolean nightEligible) {
        for (PerchedBird existing : birds) {
            if (Math.hypot(existing.perchX - wx, existing.perchY - wy) < TILES_SIZE * 3.5) return;
        }
        PerchedBird b = new PerchedBird();
        b.perchX = b.x = wx;
        b.perchY = b.y = wy;
        b.facing = rand.nextBoolean() ? 1 : -1;
        b.species = rand.nextInt(daySpeciesCount);
        b.nightCrow = nightEligible;
        b.idleTimer = 40 + rand.nextInt(120);
        birds.add(b);
    }

    private void spawnButterfly(double petalX, double petalY, int hash) {
        Butterfly bf = new Butterfly();
        bf.perchX = bf.homeX = bf.x = petalX;
        bf.perchY = petalY;
        bf.homeY = bf.y = petalY - (8 * SCALE);
        bf.phase = (hash % 628) / 100.0;
        bf.speed = 0.0075 + (hash % 10) * 0.0005;
        bf.orbitRx = (9 + (hash % 10)) * SCALE;
        bf.orbitRy = (5 + (hash % 7)) * SCALE;
        bf.variant = hash % Math.max(1, butterflySprites.length);
        butterflies.add(bf);
    }

    private void spawnLanternMoths(GameContext context) {
        if (context.getObjectManager() == null || mothSprites.length < 2) return;
        for (GameObject obj : context.getObjectManager().getAllObjects()) {
            if (!obj.isAlive()) continue;
            double lx = -1, ly = -1;
            int count = 0;
            if (obj instanceof Candle c) { lx = c.getHitBox().x - c.getXOffset() + 7.5 * SCALE; ly = c.getHitBox().y - c.getYOffset() + 31.0 * SCALE; count = 2; }
            else if (obj instanceof SaveTotem t) { lx = t.getHitBox().getCenterX(); ly = t.getHitBox().getCenterY() - 6 * SCALE; count = 3; }
            else if (obj instanceof Shop s) { lx = s.getHitBox().x - s.getXOffset() + 9 * SCALE; ly = s.getHitBox().y - s.getYOffset() + 58 * SCALE; count = 2; }
            else if (obj instanceof Table tb) { lx = tb.getHitBox().x - tb.getXOffset() + 52.5 * SCALE; ly = tb.getHitBox().y - tb.getYOffset() + 24.0 * SCALE; count = 2; }

            for (int i = 0; i < count && moths.size() < 24; i++) {
                LanternMoth m = new LanternMoth();
                m.anchorX = lx;
                m.anchorY = ly;
                m.phase = rand.nextDouble() * Math.PI * 2.0;
                m.phaseSpeed = 0.0075 + rand.nextDouble() * 0.0065;
                m.radiusX = (8.0 + rand.nextDouble() * 10.0) * SCALE;
                m.radiusY = (4.5 + rand.nextDouble() * 6.0) * SCALE;
                m.tilt = (rand.nextDouble() - 0.5) * 0.8;
                moths.add(m);
            }
        }
    }

    private void spawnDuskSeeds() {
        int count = Math.max(12, Math.min(26, levelPixelW / (TILES_SIZE * 3)));
        for (int i = 0; i < count; i++) {
            BioMote ds = new BioMote();
            ds.x = rand.nextInt(Math.max(1, levelPixelW));
            ds.y = rand.nextInt(Math.max(1, levelPixelH));
            ds.vx = (0.14 + rand.nextDouble() * 0.16) * SCALE;
            ds.vy = -(0.03 + rand.nextDouble() * 0.06) * SCALE;
            ds.phase = rand.nextDouble() * Math.PI * 2.0;
            ds.size = (2.0 + rand.nextDouble() * 1.2) * SCALE;
            ds.duskSeed = true;
            motes.add(ds);
        }
    }

    /**
     * Advances wildlife animations, reactive scattering, vine drips, and forest spores for one simulation tick.
     */
    public void update(GameContext context) {
        if (!enabledForRoom || context == null || context.getPlayer() == null) return;
        TimeCycleManager tm = context.getTimeCycleManager();
        WeatherManager wm = context.getWeatherManager();
        float dayFactor = (tm != null) ? tm.getDaylightFactor() : 0.5f;
        float nightFactor = (tm != null) ? tm.getNightFactor() : 0.5f;
        this.weatherRain = (wm != null) ? wm.getRainIntensity() : 0.0f;
        this.weatherWind = (wm != null) ? wm.getWindIntensity() : 0.0f;
        Player player = context.getPlayer();

        updateBirds(player, nightFactor, context.getCamera().getYOffset());
        updateFeathers();
        if (dayFactor > 0.15f && weatherRain < 0.25f && weatherWind < 0.78f) {
            updateButterflies(player);
        }
        if (nightFactor > 0.20f && weatherRain < 0.45f) {
            moths.forEach(m -> { m.phase += m.phaseSpeed; m.flapTick++; });
        }
        if (nightFactor > 0.50f) updateShadowEyes(player);
        updateVineDrips();
        updateFootstepSporesAndMotes(player);
        updateDistantFlock(nightFactor > 0.6f);
    }

    private void updateVineDrips() {
        for (VineDrip vd : vineDrips) {
            if (vd.splashing) {
                if (++vd.splashTick >= 14) {
                    vd.splashing = false;
                    int minWait = Math.max(35, (int) (140 - weatherRain * 95));
                    int span = Math.max(50, (int) (220 - weatherRain * 150));
                    vd.timer = minWait + rand.nextInt(span);
                }
            }
            else if (vd.falling) {
                vd.dropVy = Math.min(2.8 * SCALE, vd.dropVy + 0.055 * SCALE);
                vd.dropY += vd.dropVy;
                if (vd.dropY >= vd.floorY) {
                    vd.dropY = vd.floorY;
                    vd.falling = false;
                    vd.splashing = true;
                    vd.splashTick = 0;
                }
            }
            else if (--vd.timer <= 0) {
                vd.falling = true;
                vd.dropY = vd.tipY;
                vd.dropVy = 0.25 * SCALE;
            }
        }
    }

    private void updateFootstepSporesAndMotes(Player player) {
        if (!player.isInAir() && Math.abs(player.getHorizontalSpeed()) > 0.2) {
            footSporeTick++;
            int interval = player.checkAction(PlayerAction.DASH) ? 5 : 14;
            if (footSporeTick >= interval && motes.size() < 60) {
                footSporeTick = 0;
                BioMote bm = new BioMote();
                bm.x = player.getHitBox().getCenterX() + (rand.nextDouble() - 0.5) * 10 * SCALE;
                bm.y = player.getHitBox().getMaxY() - 2 * SCALE;
                bm.vx = -player.getFlipSign() * (0.15 + rand.nextDouble() * 0.25) * SCALE;
                bm.vy = -(0.22 + rand.nextDouble() * 0.32) * SCALE;
                bm.phase = rand.nextDouble() * Math.PI * 2.0;
                bm.size = (1.6 + rand.nextDouble() * 1.4) * SCALE;
                bm.maxAge = 65 + rand.nextInt(45);
                bm.color = rand.nextBoolean() ? new Color(65, 255, 230) : new Color(135, 255, 190);
                motes.add(bm);
            }
        }

        for (int i = motes.size() - 1; i >= 0; i--) {
            BioMote m = motes.get(i);
            m.phase += 0.04;
            if (m.duskSeed) {
                m.x += m.vx + Math.sin(m.phase) * (0.14 * SCALE);
                m.y += m.vy + Math.cos(m.phase * 0.7) * (0.10 * SCALE);
                if (m.x > levelPixelW + 40) m.x = -20;
                if (m.y < -20) m.y = levelPixelH - TILES_SIZE;
            }
            else {
                if (++m.age >= m.maxAge) { motes.remove(i); continue; }
                m.x += m.vx + Math.sin(m.phase) * (0.20 * SCALE);
                m.y += m.vy;
                m.vy *= 0.97;
            }
        }
    }

    private void updateBirds(Player player, float nightFactor, int camY) {
        double px = player.getHitBox().getCenterX(), py = player.getHitBox().getCenterY();
        boolean loud = player.checkAction(PlayerAction.DASH) || player.checkAction(PlayerAction.ATTACK) || player.getSpellState() == 1;
        double scareRadius = (loud ? 4.8 : 3.1) * TILES_SIZE;
        boolean heavyWeather = weatherRain > 0.30f;

        for (PerchedBird b : birds) {
            if (nightFactor > 0.65f && !b.nightCrow && !b.flying) continue;
            if (b.away) {
                if (!heavyWeather && --b.respawnTimer <= 0 && Math.hypot(px - b.perchX, py - b.perchY) > TILES_SIZE * 7.5) {
                    b.away = b.flying = false;
                    b.x = b.perchX;
                    b.y = b.perchY;
                    b.idleTimer = 50 + rand.nextInt(120);
                }
                continue;
            }
            if (b.flying) {
                b.x += b.vx - weatherWind * (0.45 * SCALE);
                b.y += b.vy;
                b.vy -= 0.015 * SCALE;
                b.vx *= 1.006;
                if (++b.animTick >= 10) { b.animTick = 0; b.flyFrame = 1 - b.flyFrame; }
                if (b.y < camY - 80 * SCALE) { b.away = true; b.respawnTimer = 2800 + rand.nextInt(1200); }
                continue;
            }
            if (heavyWeather) {
                launchBird(b, px, nightFactor > 0.65f);
                continue;
            }
            if (b.startleDelay > 0) {
                if (--b.startleDelay == 0) launchBird(b, px, nightFactor > 0.65f);
                continue;
            }
            if (Math.hypot(px - b.x, py - b.y) < scareRadius) {
                b.startleDelay = 1 + rand.nextInt(9);
                continue;
            }
            if (b.peckTicks > 0) b.peckTicks--;
            else if (b.hopTicks > 0) { b.hopTicks--; b.x += (b.hopTargetX - b.x) * 0.20; }
            else if (--b.idleTimer <= 0) {
                int roll = rand.nextInt(100);
                if (roll < 48) b.peckTicks = 24 + rand.nextInt(20);
                else if (roll < 78) {
                    b.hopTicks = 16;
                    b.hopTargetX = b.perchX + (rand.nextDouble() - 0.5) * 14 * SCALE;
                    b.facing = (b.hopTargetX >= b.x) ? 1 : -1;
                }
                else b.facing = -b.facing;
                b.idleTimer = 70 + rand.nextInt(160);
            }
        }
    }

    private void launchBird(PerchedBird b, double playerX, boolean isNight) {
        b.flying = true;
        int fleeDir = (b.x >= playerX) ? 1 : -1;
        if (rand.nextDouble() < 0.25) fleeDir = -fleeDir;
        b.facing = fleeDir;
        b.vx = fleeDir * (1.10 + rand.nextDouble() * 0.65) * SCALE;
        b.vy = -(1.05 + rand.nextDouble() * 0.55) * SCALE;
        b.animTick = 0;

        int speciesIdx = isNight ? crowSpeciesIndex : b.species;
        Color featherCol = (speciesIdx < birdFeatherColors.length) ? birdFeatherColors[speciesIdx] : Color.CYAN;
        for (int i = 0; i < 3 && feathers.size() < 24; i++) {
            DriftingFeather f = new DriftingFeather();
            f.x = b.x + (rand.nextDouble() - 0.5) * 6 * SCALE;
            f.y = b.y - 5 * SCALE;
            f.vx = (rand.nextDouble() - 0.5) * 0.6 * SCALE;
            f.vy = -(0.3 + rand.nextDouble() * 0.5) * SCALE;
            f.phase = rand.nextDouble() * Math.PI * 2.0;
            f.phaseSpeed = 0.045 + rand.nextDouble() * 0.03;
            f.maxAge = 110 + rand.nextInt(50);
            f.color = featherCol;
            feathers.add(f);
        }
    }

    private void updateFeathers() {
        for (int i = feathers.size() - 1; i >= 0; i--) {
            DriftingFeather f = feathers.get(i);
            if (++f.age >= f.maxAge) { feathers.remove(i); continue; }
            f.phase += f.phaseSpeed;
            f.vx *= 0.95;
            if (f.vy < 0.18 * SCALE) f.vy += 0.012 * SCALE;
            f.x += f.vx - weatherWind * (0.42 * SCALE) + Math.sin(f.phase) * (0.22 * SCALE);
            f.y += f.vy;
        }
    }

    private void updateButterflies(Player player) {
        double px = player.getHitBox().getCenterX(), py = player.getHitBox().getCenterY();
        for (Butterfly bf : butterflies) {
            bf.flapTick++;
            if (bf.scatterTimer > 0) {
                bf.scatterTimer--;
                bf.x += bf.scatterVx;
                bf.y += bf.scatterVy;
                bf.scatterVx *= 0.96;
                bf.scatterVy *= 0.96;
                bf.landingOnPetal = bf.perchedOnPetal = false;
                continue;
            }
            if (Math.hypot(px - bf.x, py - bf.y) < TILES_SIZE * 1.8 && Math.abs(player.getHorizontalSpeed()) > 0.2) {
                bf.scatterTimer = 80;
                bf.scatterVx = (bf.x >= px ? 1.0 : -1.0) * (0.75 + rand.nextDouble() * 0.55) * SCALE;
                bf.scatterVy = -(0.65 + rand.nextDouble() * 0.45) * SCALE;
                bf.landingOnPetal = bf.perchedOnPetal = false;
                continue;
            }
            if (bf.perchedOnPetal) {
                if (--bf.restTimer <= 0) bf.perchedOnPetal = false;
                continue;
            }
            if (bf.landingOnPetal) {
                bf.x += (bf.perchX - bf.x) * 0.08;
                bf.y += (bf.perchY - bf.y) * 0.08;
                if (Math.hypot(bf.perchX - bf.x, bf.perchY - bf.y) < 1.5 * SCALE) {
                    bf.x = bf.perchX;
                    bf.y = bf.perchY;
                    bf.landingOnPetal = false;
                    bf.perchedOnPetal = true;
                    bf.restTimer = 180 + rand.nextInt(180);
                }
                continue;
            }
            bf.phase += bf.speed;
            bf.x += (bf.homeX + Math.sin(bf.phase) * bf.orbitRx - bf.x) * 0.05;
            bf.y += (bf.homeY + Math.sin(bf.phase * 2.0) * bf.orbitRy - bf.y) * 0.05;
            if (rand.nextInt(520) == 0) bf.landingOnPetal = true;
        }
    }

    private void updateShadowEyes(Player player) {
        double px = player.getHitBox().getCenterX(), py = player.getHitBox().getCenterY();
        for (ShadowEyes e : shadowEyes) {
            if (e.spookCooldown > 0) { e.spookCooldown--; e.open = false; continue; }
            double dist = Math.hypot(px - e.worldX, py - e.worldY);
            if (dist < TILES_SIZE * 3.0) { e.open = false; e.spookCooldown = 500 + rand.nextInt(300); continue; }
            if (--e.stateTimer <= 0) {
                e.open = !e.open && (dist < TILES_SIZE * 11.5);
                e.stateTimer = e.open ? (260 + rand.nextInt(280)) : (180 + rand.nextInt(240));
            }
            if (e.open && ++e.blinkTick > 160) e.blinkTick = 0;
        }
    }

    private void updateDistantFlock(boolean isNight) {
        if (distantFlock.isEmpty()) {
            if (weatherRain > 0.45f) return;
            if (--flockSpawnTimer <= 0) {
                flockSpawnTimer = 2000 + rand.nextInt(1800);
                boolean l2r = rand.nextBoolean();
                double sx = l2r ? -40 * SCALE : GAME_WIDTH + 40 * SCALE;
                double by = (28 + rand.nextInt(55)) * SCALE;
                double dir = l2r ? 1.0 : -1.0;
                double vx = dir * (0.55 + rand.nextDouble() * 0.25) * SCALE;
                double vy = -(0.03 + rand.nextDouble() * 0.05) * SCALE;
                for (int i = 0, c = 3 + rand.nextInt(3); i < c; i++) {
                    DistantFlockBird fb = new DistantFlockBird();
                    fb.x = sx - dir * (i * 11 * SCALE);
                    fb.y = by + ((i % 2 == 0 ? 1 : -1) * (i * 4.5 * SCALE));
                    fb.speedX = vx;
                    fb.speedY = vy;
                    fb.flapPhase = i * 0.9;
                    fb.isBat = isNight;
                    distantFlock.add(fb);
                }
            }
            return;
        }
        distantFlock.removeIf(fb -> {
            fb.x += fb.speedX;
            fb.y += fb.speedY;
            fb.flapPhase += 0.08;
            return fb.x < -120 * SCALE || fb.x > GAME_WIDTH + 120 * SCALE;
        });
    }

    private float computeDuskFactor(TimeCycleManager tm) {
        if (tm == null) return 0.0f;
        double t = tm.getGameTimeNormalized();
        return (t < 0.64 || t > 0.84) ? 0.0f : (float) Math.sin(((t - 0.64) / 0.20) * Math.PI);
    }

    /**
     * Renders active forest wildlife, vine drips, and forest spores.
     */
    public void render(Graphics g, int xLevelOffset, int yLevelOffset, TimeCycleManager tm) {
        if (!enabledForRoom || birdSprites.length == 0) return;
        float dayFactor = (tm != null) ? tm.getDaylightFactor() : 0.5f;
        float nightFactor = (tm != null) ? tm.getNightFactor() : 0.5f;
        float duskFactor = computeDuskFactor(tm);

        float butterflyVis = dayFactor * Math.max(0.0f, 1.0f - weatherRain * 4.0f) * Math.max(0.0f, 1.0f - Math.max(0.0f, weatherWind - 0.55f) * 4.0f);
        float mothVis = nightFactor * Math.max(0.0f, 1.0f - weatherRain * 2.2f);

        Graphics2D g2d = (Graphics2D) g.create();

        renderDistantFlock(g2d);

        g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        renderVineDrips(g2d, xLevelOffset, yLevelOffset);
        renderMotesAndSeeds(g2d, xLevelOffset, yLevelOffset, duskFactor);
        if (nightFactor > 0.50f) renderShadowEyes(g2d, xLevelOffset, yLevelOffset, nightFactor);
        renderBirds(g2d, xLevelOffset, yLevelOffset, dayFactor, nightFactor);
        renderFeathers(g2d, xLevelOffset, yLevelOffset);
        if (butterflyVis > 0.05f && butterflySprites.length > 0) renderButterflies(g2d, xLevelOffset, yLevelOffset, butterflyVis);
        if (mothVis > 0.05f && mothSprites.length >= 2) renderMoths(g2d, xLevelOffset, yLevelOffset, mothVis);

        g2d.dispose();
    }

    private void renderVineDrips(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        g2d.setColor(new Color(145, 240, 250, 200));
        int dw = Math.max(1, (int) SCALE), dh = Math.max(2, (int) (3 * SCALE));
        for (VineDrip vd : vineDrips) {
            int sx = (int) Math.round(vd.tipX - xLevelOffset);
            if (sx < -16 || sx > GAME_WIDTH + 16) continue;
            if (vd.falling) {
                g2d.fillRect(sx, (int) Math.round(vd.dropY - yLevelOffset), dw, dh);
            }
            else if (vd.splashing) {
                int fy = (int) Math.round(vd.floorY - yLevelOffset);
                int spread = (int) (vd.splashTick * 0.45 * SCALE);
                int lift = (int) (Math.sin((vd.splashTick / 14.0) * Math.PI) * 3.5 * SCALE);
                g2d.fillRect(sx - spread, fy - lift, dw, dw);
                g2d.fillRect(sx + spread, fy - lift, dw, dw);
            }
        }
    }

    private void renderMotesAndSeeds(Graphics2D g2d, int xLevelOffset, int yLevelOffset, float duskFactor) {
        for (BioMote m : motes) {
            if (m.duskSeed) {
                if (duskFactor <= 0.02f) continue;
                int sx = (int) Math.round(m.x - xLevelOffset * 0.90);
                int sy = (int) Math.round(m.y - yLevelOffset * 0.90);
                if (sx < -16 || sx > GAME_WIDTH + 16 || sy < -16 || sy > GAME_HEIGHT + 16) continue;
                int a = Math.min(220, (int) (duskFactor * 200));
                int s = Math.max(2, (int) m.size);
                g2d.setColor(new Color(255, 205, 95, a / 3));
                g2d.fillOval(sx - s, sy - s, s * 2, s * 2);
                g2d.setColor(new Color(255, 248, 210, a));
                g2d.fillRect(sx, sy, Math.max(1, s / 2), Math.max(1, s / 2));
            }
            else {
                int sx = (int) Math.round(m.x - xLevelOffset);
                int sy = (int) Math.round(m.y - yLevelOffset);
                float env = (float) Math.sin(((double) m.age / m.maxAge) * Math.PI);
                int a = Math.max(0, Math.min(240, (int) (env * 230)));
                int s = Math.max(2, (int) m.size);
                g2d.setColor(new Color(m.color.getRed(), m.color.getGreen(), m.color.getBlue(), a / 3));
                g2d.fillOval(sx - s, sy - s, s * 2, s * 2);
                g2d.setColor(new Color(220, 255, 245, a));
                g2d.fillRect(sx, sy, Math.max(1, s / 2), Math.max(1, s / 2));
            }
        }
    }

    private void renderBirds(Graphics2D g2d, int xLevelOffset, int yLevelOffset, float dayFactor, float nightFactor) {
        boolean useCrow = nightFactor > 0.65f;
        Composite oldComp = g2d.getComposite();
        g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, useCrow ? 0.88f : Math.max(0.55f, 0.55f + 0.45f * dayFactor)));

        for (PerchedBird b : birds) {
            if (b.away || (useCrow && !b.nightCrow && !b.flying)) continue;
            int sx = (int) Math.round(b.x - xLevelOffset), sy = (int) Math.round(b.y - yLevelOffset);
            if (sx < -40 || sx > GAME_WIDTH + 40 || sy < -40 || sy > GAME_HEIGHT + 40) continue;

            int speciesIdx = useCrow ? crowSpeciesIndex : Math.min(b.species, birdSprites.length - 1);
            int frameIdx = b.flying ? (b.flyFrame == 0 ? F_FLY_UP : F_FLY_DOWN)
                    : (b.peckTicks > 0 ? ((b.peckTicks / 6) % 2 == 0 ? F_PECK : F_IDLE) : (b.hopTicks > 0 ? F_HOP : F_IDLE));
            BufferedImage sprite = birdSprites[speciesIdx][frameIdx];
            if (sprite == null) continue;

            int hopLift = (!b.flying && b.hopTicks > 0) ? (int) (Math.sin((b.hopTicks / 16.0) * Math.PI) * 3 * SCALE) : 0;
            int drawY = sy - birdDrawH + (int) (1.5 * SCALE) - hopLift;
            if (b.facing == 1) g2d.drawImage(sprite, sx - birdDrawW / 2, drawY, birdDrawW, birdDrawH, null);
            else g2d.drawImage(sprite, sx + birdDrawW / 2, drawY, -birdDrawW, birdDrawH, null);
        }
        g2d.setComposite(oldComp);
    }

    private void renderFeathers(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        int fw = Math.max(2, (int) (2.5 * SCALE)), fh = Math.max(1, (int) (1.2 * SCALE));
        for (DriftingFeather f : feathers) {
            float alpha = Math.max(0.0f, 1.0f - ((float) f.age / f.maxAge));
            g2d.setColor(new Color(f.color.getRed(), f.color.getGreen(), f.color.getBlue(), (int) (alpha * 220)));
            g2d.fillRect((int) Math.round(f.x - xLevelOffset), (int) Math.round(f.y - yLevelOffset), fw, fh);
        }
    }

    private void renderButterflies(Graphics2D g2d, int xLevelOffset, int yLevelOffset, float dayFactor) {
        int size = (int) (7 * SCALE);
        Composite old = g2d.getComposite();
        g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1.0f, dayFactor)));
        for (Butterfly bf : butterflies) {
            int sx = (int) Math.round(bf.x - xLevelOffset), sy = (int) Math.round(bf.y - yLevelOffset);
            if (sx < -24 || sx > GAME_WIDTH + 24 || sy < -24 || sy > GAME_HEIGHT + 24) continue;
            int frame = bf.perchedOnPetal ? 2 : ((bf.flapTick / 11) % 3);
            g2d.drawImage(butterflySprites[bf.variant][frame], sx - size / 2, sy - size / 2, size, size, null);
        }
        g2d.setComposite(old);
    }

    private void renderMoths(Graphics2D g2d, int xLevelOffset, int yLevelOffset, float nightFactor) {
        int size = (int) (5 * SCALE);
        Composite old = g2d.getComposite();
        g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(0.90f, nightFactor)));
        for (LanternMoth m : moths) {
            double lx = Math.cos(m.phase) * m.radiusX, ly = Math.sin(m.phase * 1.5) * m.radiusY;
            int sx = (int) Math.round(m.anchorX + lx * Math.cos(m.tilt) - ly * Math.sin(m.tilt) - xLevelOffset);
            int sy = (int) Math.round(m.anchorY + lx * Math.sin(m.tilt) + ly * Math.cos(m.tilt) - yLevelOffset);
            if (sx < -24 || sx > GAME_WIDTH + 24 || sy < -24 || sy > GAME_HEIGHT + 24) continue;
            g2d.drawImage(mothSprites[(m.flapTick / 12) % 2], sx - size / 2, sy - size / 2, size, size, null);
        }
        g2d.setComposite(old);
    }

    private void renderShadowEyes(Graphics2D g2d, int xLevelOffset, int yLevelOffset, float nightFactor) {
        int eyeW = Math.max(1, (int) (1.4 * SCALE)), eyeH = Math.max(1, (int) (1.2 * SCALE)), gap = Math.max(2, (int) (3.2 * SCALE));
        int alpha = Math.min(225, (int) (nightFactor * 225));
        for (ShadowEyes e : shadowEyes) {
            if (!e.open || (e.blinkTick >= 60 && e.blinkTick <= 68) || (e.blinkTick >= 78 && e.blinkTick <= 86)) continue;
            int sx = (int) Math.round(e.worldX - xLevelOffset), sy = (int) Math.round(e.worldY - yLevelOffset);
            if (sx < -20 || sx > GAME_WIDTH + 20 || sy < -20 || sy > GAME_HEIGHT + 20) continue;
            g2d.setColor(new Color(e.eyeColor.getRed(), e.eyeColor.getGreen(), e.eyeColor.getBlue(), alpha / 3));
            g2d.fillOval(sx - gap - eyeW, sy - eyeH, eyeW * 3, eyeH * 3);
            g2d.fillOval(sx + gap - eyeW, sy - eyeH, eyeW * 3, eyeH * 3);
            g2d.setColor(new Color(e.eyeColor.getRed(), e.eyeColor.getGreen(), e.eyeColor.getBlue(), alpha));
            g2d.fillRect(sx - gap, sy, eyeW, eyeH);
            g2d.fillRect(sx + gap, sy, eyeW, eyeH);
        }
    }

    private void renderDistantFlock(Graphics2D g2d) {
        int px = Math.max(1, (int) SCALE);
        for (DistantFlockBird fb : distantFlock) {
            int sx = (int) Math.round(fb.x), sy = (int) Math.round(fb.y);
            int wingY = Math.sin(fb.flapPhase) >= 0 ? (sy - px) : (sy + px);
            g2d.setColor(fb.isBat ? new Color(16, 18, 28, 175) : new Color(22, 42, 48, 155));
            g2d.fillRect(sx, sy, px * 2, px);
            g2d.fillRect(sx - px * 2, wingY, px * 2, px);
            g2d.fillRect(sx + px * 2, wingY, px * 2, px);
        }
    }

    public void reset() {
        enabledForRoom = false;
        birds.clear();
        feathers.clear();
        butterflies.clear();
        moths.clear();
        shadowEyes.clear();
        distantFlock.clear();
        vineDrips.clear();
        motes.clear();
    }
}