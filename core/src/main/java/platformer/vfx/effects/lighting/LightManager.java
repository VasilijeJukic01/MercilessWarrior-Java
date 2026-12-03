package platformer.vfx.effects.lighting;

import platformer.engine.core.GameContext;
import platformer.vfx.effects.TimeCycleManager;
import platformer.vfx.effects.weather.WeatherManager;
import platformer.gameplay.entities.enemies.Enemy;
import platformer.world.gameObjects.GameObject;
import platformer.world.gameObjects.objects.Candle;
import platformer.world.gameObjects.objects.Lava;
import platformer.world.gameObjects.objects.Shop;
import platformer.world.gameObjects.objects.Table;
import platformer.world.gameObjects.objects.traps.Spike;
import platformer.world.levels.Level;
import platformer.world.levels.PlacedDecoration;
import platformer.world.levels.info.RoomData;
import platformer.world.levels.metadata.DecorationMetadata;
import platformer.world.levels.metadata.LightMetadata;
import platformer.shared.utils.ImageUtils;

import java.awt.*;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static platformer.shared.constants.AnimConstants.LIGHT_ANIM_SPEED;
import static platformer.shared.constants.Constants.*;

/**
 * Manages all screen-wide lighting, dynamic light sources, transient combat light pulses, and atmospheric color grading.
 */
public class LightManager {

    private static class TransientLightPulse {
        final double worldX, worldY;
        final int maxRadius;
        final Color color;
        final int maxTicks;
        final float peakIntensity;
        int tick = 0;

        TransientLightPulse(double worldX, double worldY, int maxRadius, Color color, int maxTicks, float peakIntensity) {
            this.worldX = worldX;
            this.worldY = worldY;
            this.maxRadius = Math.max(8, maxRadius);
            this.color = color;
            this.maxTicks = Math.max(1, maxTicks);
            this.peakIntensity = Math.max(0.05f, Math.min(1.0f, peakIntensity));
        }
    }

    private GameContext context;

    /**
     * Off-screen composite buffer where darkness, erased light masks, and colored light tints are assembled
     * at {@code 1 / LIGHTMAP_SCALE} resolution before being bilinearly upscaled to the screen.
     */
    private final BufferedImage lightmap;

    /**
     * Downscaling factor for the lightmap buffer. A factor of 4 reduces pixel fill-rate cost by 16x while preserving smooth radial gradients when drawn with bilinear interpolation.
     */
    private static final int LIGHTMAP_SCALE = 4;
    private static final int MAX_LIGHT_TEXTURES = 64;
    private static final int MAX_DYNAMIC_HALOS = 48;
    private static final int MAX_TRANSIENT_PULSES = 16;

    private BufferedImage playerLightTexture, enemyLightTexture, objectLightTexture, shopLightTexture, lanternHaloTexture;
    private final Map<String, BufferedImage> lightTextureCache = new LinkedHashMap<>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> eldest) {
            return size() > MAX_LIGHT_TEXTURES;
        }
    };
    private final Map<String, BufferedImage> dynamicHaloCache = new LinkedHashMap<>(24, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> eldest) {
            return size() > MAX_DYNAMIC_HALOS;
        }
    };
    private final List<TransientLightPulse> transientLights = new ArrayList<>();

    /**
     * Cached room-sized buffers holding pre-baked white cutout masks and colored glow tints for all stationary decorations and metadata lights in the current level.
     * Rebuilt only when the active level or restoration state changes.
     */
    private Level cachedStaticLevel = null;
    private boolean cachedRestoredState = false;
    private BufferedImage staticRoomWhiteMap = null;
    private BufferedImage staticRoomColorMap = null;
    private boolean hasStaticColoredLights = false;

    private Color ambientDarkness;
    private int fadeBackAnimTick = 0;
    private int currentAmbientAlpha = 130, ambientAlpha = 130;
    private double pulseTimer = 0.0;
    private boolean ambientDarknessOverridden = false;
    private boolean isFadingBack = false;

    // TimeCycle
    private Color timeCycleTintColor = new Color(0, 0, 0, 0);
    private static final float MIN_CANDLE_GLOW_ALPHA = 0.0f;
    private static final float MAX_CANDLE_GLOW_ALPHA = 1.0f;

    public LightManager() {
        this.lightmap = ImageUtils.createCompatibleImage(GAME_WIDTH / LIGHTMAP_SCALE, GAME_HEIGHT / LIGHTMAP_SCALE);
        this.ambientDarkness = new Color(0, 0, 0, currentAmbientAlpha);
        initLightTextures();
    }

    public void wire(GameContext context) {
        this.context = context;
    }

    /**
     * Spawns a transient dynamic light pulse at world coordinates that cuts through darkness and casts colored bounce light onto nearby terrain.
     */
    public void triggerCombatLightPulse(double worldX, double worldY, int worldRadius, Color color, int durationTicks, float peakIntensity) {
        if (color == null) return;
        if (transientLights.size() >= MAX_TRANSIENT_PULSES) {
            transientLights.remove(0);
        }
        transientLights.add(new TransientLightPulse(worldX, worldY, worldRadius, color, durationTicks, peakIntensity));
    }

    private void initLightTextures() {
        float[] coreFractions = new float[]{0f, 0.42f, 1f};
        Color[] coreColors = new Color[]{Color.WHITE, new Color(1.0f, 1.0f, 1.0f, 0.92f), new Color(1.0f, 1.0f, 1.0f, 0f)};

        this.lanternHaloTexture = createLanternHaloTexture((int) (88 * SCALE));

        int playerDiameter = Math.max(2, (int) (PLAYER_LIGHT_RADIUS * 2.5f) / LIGHTMAP_SCALE);
        playerLightTexture = createLightTexture(playerDiameter, new float[]{0f, 1f}, new Color[]{Color.WHITE, new Color(1.0f, 1.0f, 1.0f, 0f)});

        int enemyDiameter = Math.max(2, (int) (PLAYER_LIGHT_RADIUS * 2.0f) / LIGHTMAP_SCALE);
        enemyLightTexture = createLightTexture(enemyDiameter, new float[]{0f, 1f}, new Color[]{Color.WHITE, new Color(1.0f, 1.0f, 1.0f, 0f)});

        int objectDiameter = Math.max(2, (int) (CANDLE_LIGHT_RADIUS * 1.9f) / LIGHTMAP_SCALE);
        objectLightTexture = createLightTexture(objectDiameter, coreFractions, coreColors);

        int shopDiameter = Math.max(2, (int) (CANDLE_LIGHT_RADIUS * 3.2f) / LIGHTMAP_SCALE);
        shopLightTexture = createLightTexture(shopDiameter, coreFractions, coreColors);
    }

    private BufferedImage createLanternHaloTexture(int diameter) {
        int d = Math.max(4, diameter);
        BufferedImage tex = new BufferedImage(d, d, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2d = tex.createGraphics();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        float cx = d / 2.0f;
        float cy = d / 2.0f;
        float outerRadius = d / 2.0f;

        RadialGradientPaint outerHalo = new RadialGradientPaint(
                new Point2D.Float(cx, cy),
                outerRadius,
                new float[]{0.0f, 0.45f, 1.0f},
                new Color[]{
                        new Color(255, 160, 40, 135),
                        new Color(245, 95, 15, 65),
                        new Color(200, 50, 0, 0)
                }
        );
        g2d.setPaint(outerHalo);
        g2d.fillOval(0, 0, d, d);

        float coreRadius = outerRadius * (14.0f / 44.0f);
        RadialGradientPaint coreGlow = new RadialGradientPaint(
                new Point2D.Float(cx, cy),
                coreRadius,
                new float[]{0.0f, 1.0f},
                new Color[]{
                        new Color(255, 235, 150, 175),
                        new Color(255, 160, 40, 0)
                }
        );
        g2d.setPaint(coreGlow);
        int coreD = Math.round(coreRadius * 2);
        g2d.fillOval(Math.round(cx - coreRadius), Math.round(cy - coreRadius), coreD, coreD);

        g2d.dispose();
        return tex;
    }

    private BufferedImage createDynamicHaloTexture(int diameter, Color color) {
        int d = Math.max(8, diameter);
        BufferedImage tex = ImageUtils.createCompatibleImage(d, d);
        Graphics2D g2d = tex.createGraphics();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        float cx = d / 2.0f;
        float cy = d / 2.0f;
        float outerR = d / 2.0f;
        int r = color.getRed(), g = color.getGreen(), b = color.getBlue();

        RadialGradientPaint outer = new RadialGradientPaint(
                new Point2D.Float(cx, cy),
                outerR,
                new float[]{0.0f, 0.42f, 1.0f},
                new Color[]{new Color(r, g, b, 145), new Color(r, g, b, 55), new Color(r, g, b, 0)}
        );
        g2d.setPaint(outer);
        g2d.fillOval(0, 0, d, d);

        float coreR = outerR * 0.34f;
        RadialGradientPaint core = new RadialGradientPaint(
                new Point2D.Float(cx, cy),
                coreR,
                new float[]{0.0f, 1.0f},
                new Color[]{new Color(Math.min(255, r + 65), Math.min(255, g + 65), Math.min(255, b + 65), 165), new Color(r, g, b, 0)}
        );
        g2d.setPaint(core);
        int coreD = Math.round(coreR * 2);
        g2d.fillOval(Math.round(cx - coreR), Math.round(cy - coreR), coreD, coreD);

        g2d.dispose();
        return tex;
    }

    private BufferedImage createLightTexture(int diameter, float[] fractions, Color[] colors) {
        BufferedImage texture = new BufferedImage(diameter, diameter, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2d = texture.createGraphics();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Point2D center = new Point2D.Float(diameter / 2.0f, diameter / 2.0f);
        float radius = diameter / 2.0f;
        RadialGradientPaint p = new RadialGradientPaint(center, radius, fractions, colors);
        g2d.setPaint(p);
        g2d.fillRect(0, 0, diameter, diameter);
        g2d.dispose();
        return texture;
    }

    /**
     * Creates a pre-rendered circular gradient texture for a colored light source (such as glowing crystals or lanterns).
     * <p>
     * Uses a 3-stop falloff ({@code 0.0 -> 0.5 -> 1.0}) so adjacent overlapping lights blend without creating harsh saturation rings.
     *
     * @param diameter The diameter of the light texture in lightmap pixels.
     * @param color    The base RGB color of the light source.
     * @return A {@link BufferedImage} containing the pre-rendered colored light gradient.
     */
    private BufferedImage createColoredLightTexture(int diameter, Color color) {
        if (diameter <= 0) return new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        BufferedImage texture = new BufferedImage(diameter, diameter, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2d = texture.createGraphics();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Point2D center = new Point2D.Float(diameter / 2.0f, diameter / 2.0f);
        float radius = diameter / 2.0f;

        Color centerCol = new Color(color.getRed(), color.getGreen(), color.getBlue(), 190);
        Color midCol = new Color(color.getRed(), color.getGreen(), color.getBlue(), 75);
        Color transparentColor = new Color(color.getRed(), color.getGreen(), color.getBlue(), 0);
        Color[] colors = {centerCol, midCol, transparentColor};
        float[] fractions = {0.0f, 0.5f, 1.0f};

        RadialGradientPaint p = new RadialGradientPaint(center, radius, fractions, colors);
        g2d.setPaint(p);
        g2d.fillOval(0, 0, diameter, diameter);
        g2d.dispose();
        return texture;
    }

    // Update
    /**
     * Main update loop for the lighting system.
     * Synchronizes with the {@link TimeCycleManager} and updates ambient darkness transitions, glow pulsation, and screen flashes.
     *
     * @param timeManager The manager providing the normalized in-game time of day.
     */
    public void update(TimeCycleManager timeManager) {
        calculateTimeCycleEffects(timeManager);
        updateAmbientDarknessAndEffects();
        updatePulse();
        updateTransientLights();
    }

    private void updateTransientLights() {
        for (int i = transientLights.size() - 1; i >= 0; i--) {
            TransientLightPulse p = transientLights.get(i);
            p.tick++;
            if (p.tick >= p.maxTicks) {
                transientLights.remove(i);
            }
        }
    }

    /**
     * Calculates the baseline color tint and target ambient darkness for the current time of day.
     * Uses cosine easing across Night, Dawn, Day, and Dusk so transitions have zero harsh seams.
     */
    private void calculateTimeCycleEffects(TimeCycleManager timeManager) {
        if (ambientDarknessOverridden) return;
        double t = timeManager.getGameTimeNormalized();

        Color nightTint = new Color(5, 10, 42);
        Color dawnTint = new Color(165, 135, 195);
        Color dayTint = new Color(255, 250, 225);
        Color duskTint = new Color(255, 150, 95);

        int nightTintAlpha = 95, dawnTintAlpha = 42, dayTintAlpha = 14, duskTintAlpha = 55;
        int nightDarkness = 215, dawnDarkness = 145, dayDarkness = 75, duskDarkness = 155;

        Color tint;
        int tintAlpha, darknessAlpha;
        if (t >= TimeCycleManager.DAWN_START && t < TimeCycleManager.DAWN_END) {
            double p = (t - TimeCycleManager.DAWN_START) / (TimeCycleManager.DAWN_END - TimeCycleManager.DAWN_START);
            if (p < 0.5) {
                float ease = cosineEase(p * 2.0);
                tint = interpolateColor(nightTint, dawnTint, ease);
                tintAlpha = interpolate(nightTintAlpha, dawnTintAlpha, ease);
                darknessAlpha = interpolate(nightDarkness, dawnDarkness, ease);
            }
            else {
                float ease = cosineEase((p - 0.5) * 2.0);
                tint = interpolateColor(dawnTint, dayTint, ease);
                tintAlpha = interpolate(dawnTintAlpha, dayTintAlpha, ease);
                darknessAlpha = interpolate(dawnDarkness, dayDarkness, ease);
            }
        }
        else if (t >= TimeCycleManager.DAWN_END && t < TimeCycleManager.DUSK_START) {
            tint = dayTint;
            tintAlpha = dayTintAlpha;
            darknessAlpha = dayDarkness;
        }
        else if (t >= TimeCycleManager.DUSK_START && t < TimeCycleManager.DUSK_END) {
            double p = (t - TimeCycleManager.DUSK_START) / (TimeCycleManager.DUSK_END - TimeCycleManager.DUSK_START);
            if (p < 0.5) {
                float ease = cosineEase(p * 2.0);
                tint = interpolateColor(dayTint, duskTint, ease);
                tintAlpha = interpolate(dayTintAlpha, duskTintAlpha, ease);
                darknessAlpha = interpolate(dayDarkness, duskDarkness, ease);
            }
            else {
                float ease = cosineEase((p - 0.5) * 2.0);
                tint = interpolateColor(duskTint, nightTint, ease);
                tintAlpha = interpolate(duskTintAlpha, nightTintAlpha, ease);
                darknessAlpha = interpolate(duskDarkness, nightDarkness, ease);
            }
        }
        else {
            tint = nightTint;
            tintAlpha = nightTintAlpha;
            darknessAlpha = nightDarkness;
        }

        WeatherManager wm = (context != null) ? context.getWeatherManager() : null;
        if (wm != null && !wm.isOutdoorWeatherSuppressed()) {
            float cloudCover = wm.getCloudCover();
            float fog = wm.getFogDensity();
            float daylight = timeManager.getDaylightFactor();

            if (cloudCover > 0.01f) {
                Color overcastTint = new Color(68, 88, 112);
                tint = interpolateColor(tint, overcastTint, Math.min(0.65f, cloudCover * (0.28f + 0.37f * daylight)));
                tintAlpha = Math.min(115, tintAlpha + Math.round(cloudCover * 32.0f * (0.35f + 0.65f * daylight)));
                darknessAlpha = Math.min(228, darknessAlpha + Math.round(cloudCover * (12.0f + 40.0f * daylight)));
            }
            if (fog > 0.05f) {
                Color fogTint = new Color(135, 178, 178);
                tint = interpolateColor(tint, fogTint, Math.min(0.45f, fog * 0.42f));
                tintAlpha = Math.min(105, tintAlpha + Math.round(fog * 18.0f * (0.4f + 0.6f * daylight)));
            }
        }

        this.timeCycleTintColor = new Color(tint.getRed(), tint.getGreen(), tint.getBlue(), tintAlpha);
        this.ambientAlpha = darknessAlpha;
    }

    private float cosineEase(double t) {
        double clamped = Math.max(0.0, Math.min(1.0, t));
        return (float) ((1.0 - Math.cos(clamped * Math.PI)) * 0.5);
    }

    /**
     * Returns a smooth [0.0 .. 1.0] intensity multiplier for candles, shops, and artificial light sources
     * based on current ambient darkness, so lights fade out gently at dawn and fade in gently at dusk.
     */
    private float getArtificialLightIntensity() {
        if (ambientDarknessOverridden) return 1.0f;
        float norm = (currentAmbientAlpha - 80.0f) / (215.0f - 80.0f);
        float clamped = Math.max(0.0f, Math.min(1.0f, norm));
        return clamped * clamped * (3.0f - 2.0f * clamped);
    }

    /**
     * Updates the current ambient darkness alpha, handling gradual day/night transitions, rapid recovery after lightning flashes ({@code isFadingBack}), and persistent boss/interior overrides.
     */
    private void updateAmbientDarknessAndEffects() {
        int targetAlpha = this.ambientAlpha;

        if (ambientDarknessOverridden) {
            if (currentAmbientAlpha < targetAlpha) {
                currentAmbientAlpha = Math.min(currentAmbientAlpha + 5, targetAlpha);
            }
        }
        // Faster recovery from lightning/spell flash effects
        else if (isFadingBack) {
            fadeBackAnimTick++;
            if (fadeBackAnimTick >= LIGHT_ANIM_SPEED / 2) {
                fadeBackAnimTick = 0;
                currentAmbientAlpha += 50;
                if (currentAmbientAlpha >= targetAlpha) {
                    currentAmbientAlpha = targetAlpha;
                    isFadingBack = false;
                }
            }
        }
        else {
            if (currentAmbientAlpha < targetAlpha) {
                currentAmbientAlpha = Math.min(currentAmbientAlpha + 2, targetAlpha);
            }
            else if (currentAmbientAlpha > targetAlpha) {
                currentAmbientAlpha = Math.max(currentAmbientAlpha - 2, targetAlpha);
            }
        }
        this.ambientDarkness = new Color(0, 0, 0, currentAmbientAlpha);
    }

    /**
     * Advances the phase timer that drives the sine-wave pulsation of candle and shop glows.
     */
    private void updatePulse() {
        pulseTimer += 0.02;
        if (pulseTimer > Math.PI * 200.0) {
            pulseTimer -= Math.PI * 200.0;
        }
    }

    // Render
    /**
     * Renders the lighting pass over the world terrain and objects.
     * <p>
     * The rendering sequence is:
     * <ol>
     *     <li>Ensures the current room's stationary decoration/metadata lights are baked into {@link #staticRoomWhiteMap} and {@link #staticRoomColorMap}.</li>
     *     <li>Assembles the per-frame {@link #lightmap} at {@code 1 / LIGHTMAP_SCALE} resolution (combining ambient darkness, dynamic entity cutouts, and the static room light maps).</li>
     *     <li>Upscales the composite {@link #lightmap} to full screen resolution using bilinear interpolation.</li>
     *     <li>Draws pulsing cosmetic bloom sprites ({@link #glowObjects}) on top of candles and shops.</li>
     * </ol>
     *
     * @param g            The graphics context used for rendering.
     * @param xLevelOffset The horizontal camera offset in world pixels.
     * @param yLevelOffset The vertical camera offset in world pixels.
     */
    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        ensureStaticRoomLightsBuilt();
        prepareLightAndColorMaps(xLevelOffset, yLevelOffset);

        Graphics2D g2d = (Graphics2D) g;
        g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2d.drawImage(lightmap, 0, 0, GAME_WIDTH, GAME_HEIGHT, null);
        g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);

        glowObjects(g2d, xLevelOffset, yLevelOffset);
    }

    public void renderPostProcessing(Graphics g) {
        renderTimeCycleTint(g);
    }

    /**
     * Lazily builds and caches the full-room static light buffers ({@link #staticRoomWhiteMap} and {@link #staticRoomColorMap}) for the active level.
     * <p>
     * Stationary light sources (such as glowing cave crystals, bioluminescent mushrooms, village buildings, and JSON metadata lights)
     * never move during gameplay. By baking all of them once into a pair of room-sized {@link BufferedImage}s at {@code 1 / LIGHTMAP_SCALE}
     * resolution when the player enters the room, the engine avoids iterating the tilemap and drawing dozens of radial gradients every frame.
     */
    public void ensureStaticRoomLightsBuilt() {
        Level currentLevel = context.getLevelManager().getCurrentLevel();
        if (currentLevel == null) return;
        boolean isRestored = context.getWorldMemoryManager() != null && context.getWorldMemoryManager().hasFlag("RESTORED_" + context.getLevelManager().getCurrentLevelId());

        if (currentLevel == cachedStaticLevel && isRestored == cachedRestoredState && staticRoomWhiteMap != null) {
            return;
        }

        cachedStaticLevel = currentLevel;
        cachedRestoredState = isRestored;
        hasStaticColoredLights = false;

        int roomLmW = Math.max(1, (currentLevel.getLevelTilesWidth() * TILES_SIZE) / LIGHTMAP_SCALE);
        int roomLmH = Math.max(1, (currentLevel.getLevelTilesHeight() * TILES_SIZE) / LIGHTMAP_SCALE);
        staticRoomWhiteMap = ImageUtils.createCompatibleImage(roomLmW, roomLmH);
        staticRoomColorMap = ImageUtils.createCompatibleImage(roomLmW, roomLmH);

        Graphics2D wG2d = staticRoomWhiteMap.createGraphics();
        Graphics2D cG2d = staticRoomColorMap.createGraphics();
        try {
            for (PlacedDecoration deco : currentLevel.getDecorations()) {
                DecorationMetadata decoMeta = context.getLevelManager().getDecorationMetadata(deco.getResolvedTileset(), deco.getId());
                if (decoMeta == null) continue;
                String lookupId = decoMeta.getId();
                if (isRestored && DecorationLightManager.getInstance().getLightData(lookupId + "_LIVELY") != null) {
                    lookupId = lookupId + "_LIVELY";
                }
                DecorationLightData lightData = DecorationLightManager.getInstance().getLightData(lookupId);
                if (lightData != null) {
                    bakeSingleDecorationLight(wG2d, cG2d, lightData, decoMeta, deco);
                    hasStaticColoredLights = true;
                }
            }

            RoomData roomData = currentLevel.getRoomData();
            if (roomData != null && roomData.getLights() != null) {
                for (LightMetadata light : roomData.getLights()) {
                    bakeMetadataLight(wG2d, cG2d, light);
                    hasStaticColoredLights = true;
                }
            }
            for (Lava lava : context.getObjectManager().getObjects(Lava.class)) {
                bakeLavaPoolLight(wG2d, cG2d, lava);
                hasStaticColoredLights = true;
            }
            for (Candle candle : context.getObjectManager().getObjects(Candle.class)) {
                bakeCandleLight(wG2d, cG2d, candle);
                hasStaticColoredLights = true;
            }
            for (Spike spike : context.getObjectManager().getObjects(Spike.class)) {
                bakeSpikeLight(wG2d, cG2d, spike);
                hasStaticColoredLights = true;
            }
        } finally {
            wG2d.dispose();
            cG2d.dispose();
        }
    }

    /**
     * Bakes a single decoration's white cutout mask and colored glow gradient into the room's static light buffers.
     */
    private void bakeSingleDecorationLight(Graphics2D wG2d, Graphics2D cG2d, DecorationLightData lightData, DecorationMetadata decoMeta, PlacedDecoration deco) {
        try {
            double scaleMult = Math.max(Math.abs(deco.getScaleX()), Math.abs(deco.getScaleY()));
            if (scaleMult <= 0) scaleMult = 1.0;

            int lmRadius = Math.max(2, (int) (lightData.getLightRadius() * SCALE * scaleMult) / LIGHTMAP_SCALE);
            int lmDiameter = lmRadius * 2;

            Color lightColor = Color.decode(lightData.getLightColor());
            String colorCacheKey = lightColor.getRGB() + "_" + lmRadius;
            String whiteCacheKey = "white_" + lmRadius;
            BufferedImage coloredTex = lightTextureCache.computeIfAbsent(colorCacheKey, k -> createColoredLightTexture(lmDiameter, lightColor));
            BufferedImage whiteTex = lightTextureCache.computeIfAbsent(whiteCacheKey, k -> createLightTexture(lmDiameter, new float[]{0f, 1f}, new Color[]{Color.WHITE, new Color(1.0f, 1.0f, 1.0f, 0f)}));

            int customOffX = (int) (deco.getOffsetX() / 2.0 * SCALE), customOffY = (int) (deco.getOffsetY() / 2.0 * SCALE);
            int offsetX = (int) (decoMeta.getXOffset() / 2.0 * SCALE) + customOffX, offsetY = (int) (decoMeta.getYOffset() / 2.0 * SCALE) + customOffY;
            int decoWid = (int) (decoMeta.getWid() / 2.0 * SCALE), decoHei = (int) (decoMeta.getHei() / 2.0 * SCALE);
            int centerX = (deco.getX() * TILES_SIZE + offsetX + decoWid / 2) / LIGHTMAP_SCALE;
            int centerY = (deco.getY() * TILES_SIZE + offsetY + decoHei / 2) / LIGHTMAP_SCALE;

            cG2d.drawImage(coloredTex, centerX - lmRadius, centerY - lmRadius, null);
            wG2d.drawImage(whiteTex, centerX - lmRadius, centerY - lmRadius, null);
        } catch (NumberFormatException ignored) {}
    }

    /**
     * Bakes a point light defined in the level's JSON metadata (such as interior tavern lights) into the static room buffers.
     */
    private void bakeMetadataLight(Graphics2D wG2d, Graphics2D cG2d, LightMetadata light) {
        try {
            int lmRadius = Math.max(2, (int) (light.getRadius() * SCALE) / LIGHTMAP_SCALE);
            int lmDiameter = lmRadius * 2;
            Color lightColor = Color.decode(light.getColor());
            String colorCacheKey = lightColor.getRGB() + "_" + lmRadius;
            String whiteCacheKey = "white_" + lmRadius;
            BufferedImage coloredTex = lightTextureCache.computeIfAbsent(colorCacheKey, k -> createColoredLightTexture(lmDiameter, lightColor));
            BufferedImage whiteTex = lightTextureCache.computeIfAbsent(whiteCacheKey, k -> createLightTexture(lmDiameter, new float[]{0f, 1f}, new Color[]{Color.WHITE, new Color(1.0f, 1.0f, 1.0f, 0f)}));
            int centerX = (int) Math.round(((light.getX() + 0.5) * TILES_SIZE) / LIGHTMAP_SCALE);
            int centerY = (int) Math.round(((light.getY() + 0.5) * TILES_SIZE) / LIGHTMAP_SCALE);
            cG2d.drawImage(coloredTex, centerX - lmRadius, centerY - lmRadius, null);
            wG2d.drawImage(whiteTex, centerX - lmRadius, centerY - lmRadius, null);
        } catch (Exception ignored) {}
    }

    private void bakeCandleLight(Graphics2D wG2d, Graphics2D cG2d, Candle candle) {
        int lmRadius = Math.max(2, (int) (95 * SCALE) / LIGHTMAP_SCALE);
        int lmDiameter = lmRadius * 2;
        Color lanternColor = new Color(255, 145, 25);

        String colorKey = lanternColor.getRGB() + "_" + lmRadius;
        String whiteKey = "white_" + lmRadius;
        BufferedImage coloredTex = lightTextureCache.computeIfAbsent(colorKey, k -> createColoredLightTexture(lmDiameter, lanternColor));
        BufferedImage whiteTex = lightTextureCache.computeIfAbsent(whiteKey, k -> createLightTexture(lmDiameter, new float[]{0f, 1f}, new Color[]{Color.WHITE, new Color(1.0f, 1.0f, 1.0f, 0f)}));

        int lanternWorldX = (int) (candle.getHitBox().x - candle.getXOffset() + 7.5 * SCALE);
        int lanternWorldY = (int) (candle.getHitBox().y - candle.getYOffset() + 31.0 * SCALE);
        int centerX = lanternWorldX / LIGHTMAP_SCALE;
        int centerY = lanternWorldY / LIGHTMAP_SCALE;
        cG2d.drawImage(coloredTex, centerX - lmRadius, centerY - lmRadius, null);
        wG2d.drawImage(whiteTex, centerX - lmRadius, centerY - lmRadius, null);
    }

    private void bakeLavaPoolLight(Graphics2D wG2d, Graphics2D cG2d, Lava lava) {
        int lmRadius = Math.max(2, (int) (85 * SCALE) / LIGHTMAP_SCALE);
        int lmDiameter = lmRadius * 2;
        Color lavaGlow = new Color(255, 95, 15);

        String colorKey = lavaGlow.getRGB() + "_" + lmRadius;
        String whiteKey = "white_" + lmRadius;
        BufferedImage coloredTex = lightTextureCache.computeIfAbsent(colorKey, k -> createColoredLightTexture(lmDiameter, lavaGlow));
        BufferedImage whiteTex = lightTextureCache.computeIfAbsent(whiteKey, k -> createLightTexture(lmDiameter, new float[]{0f, 1f}, new Color[]{Color.WHITE, new Color(1.0f, 1.0f, 1.0f, 0f)}));

        for (Point anchor : lava.getLightAnchorPoints()) {
            int centerX = anchor.x / LIGHTMAP_SCALE;
            int centerY = anchor.y / LIGHTMAP_SCALE;
            cG2d.drawImage(coloredTex, centerX - lmRadius, centerY - lmRadius, null);
            wG2d.drawImage(whiteTex, centerX - lmRadius, centerY - lmRadius, null);
        }
    }

    private void bakeSpikeLight(Graphics2D wG2d, Graphics2D cG2d, Spike spike) {
        int lmRadius = Math.max(2, (int) (34 * SCALE) / LIGHTMAP_SCALE);
        int lmDiameter = lmRadius * 2;
        Color glintTint = new Color(90, 225, 240);

        String colorKey = glintTint.getRGB() + "_" + lmRadius;
        String whiteKey = "white_" + lmRadius;
        BufferedImage coloredTex = lightTextureCache.computeIfAbsent(colorKey, k -> createColoredLightTexture(lmDiameter, glintTint));
        BufferedImage whiteTex = lightTextureCache.computeIfAbsent(whiteKey, k -> createLightTexture(lmDiameter, new float[]{0f, 1f}, new Color[]{new Color(1.0f, 1.0f, 1.0f, 0.55f), new Color(1.0f, 1.0f, 1.0f, 0f)}));

        int centerX = (int) spike.getHitBox().getCenterX() / LIGHTMAP_SCALE;
        int centerY = (int) spike.getHitBox().getCenterY() / LIGHTMAP_SCALE;
        cG2d.drawImage(coloredTex, centerX - lmRadius, centerY - lmRadius, null);
        wG2d.drawImage(whiteTex, centerX - lmRadius, centerY - lmRadius, null);
    }

    /**
     * Constructs the per-frame {@link #lightmap} on an off-screen buffer:
     * <ol>
     *     <li>Fills the buffer with the current {@link #ambientDarkness} using {@link AlphaComposite#Src} (replacing both clear and fill in one pass).</li>
     *     <li>Switches to {@link AlphaComposite#DstOut} to punch out light holes for the player, dynamic objects, and the pre-baked {@link #staticRoomWhiteMap}.</li>
     *     <li>Overlays the pre-baked {@link #staticRoomColorMap} at {@code 0.26f} opacity so colored lights softly tint the illuminated areas.</li>
     * </ol>
     *
     * @param xLevelOffset The horizontal camera offset in world pixels.
     * @param yLevelOffset The vertical camera offset in world pixels.
     */
    private void prepareLightAndColorMaps(int xLevelOffset, int yLevelOffset) {
        int lmW = lightmap.getWidth();
        int lmH = lightmap.getHeight();
        int srcX = xLevelOffset / LIGHTMAP_SCALE;
        int srcY = yLevelOffset / LIGHTMAP_SCALE;

        float lightStrength = getArtificialLightIntensity();
        Graphics2D lightmapG2d = lightmap.createGraphics();
        try {
            lightmapG2d.setComposite(AlphaComposite.Src);
            lightmapG2d.setColor(ambientDarkness);
            lightmapG2d.fillRect(0, 0, lmW, lmH);

            lightmapG2d.setComposite(AlphaComposite.getInstance(AlphaComposite.DST_OUT, Math.max(0.35f, lightStrength)));
            drawLightSource(lightmapG2d, playerLightTexture, context.getPlayer().getHitBox(), xLevelOffset, yLevelOffset);
            if (lightStrength > 0.02f) {
                lightmapG2d.setComposite(AlphaComposite.getInstance(AlphaComposite.DST_OUT, lightStrength));
                renderAllLightSources(lightmapG2d, xLevelOffset, yLevelOffset);
            }

            if (hasStaticColoredLights && staticRoomWhiteMap != null && lightStrength > 0.02f) {
                lightmapG2d.setComposite(AlphaComposite.getInstance(AlphaComposite.DST_OUT, lightStrength));
                lightmapG2d.drawImage(staticRoomWhiteMap, -srcX, -srcY, null);
                lightmapG2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.26f * lightStrength));
                lightmapG2d.drawImage(staticRoomColorMap, -srcX, -srcY, null);
            }

            if (!transientLights.isEmpty()) {
                renderTransientLightsToLightmap(lightmapG2d, xLevelOffset, yLevelOffset);
            }
        } finally {
            lightmapG2d.dispose();
        }
    }

    private void renderTransientLightsToLightmap(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        for (int i = 0; i < transientLights.size(); i++) {
            TransientLightPulse p = transientLights.get(i);
            float progress = (float) p.tick / p.maxTicks;
            float life = (float) Math.pow(1.0 - progress, 1.45);
            if (life <= 0.02f) continue;

            float radiusScale = 0.60f + 0.40f * (1.0f - (float) Math.pow(1.0 - Math.min(1.0, progress * 2.5), 3));
            int rawLmRadius = Math.max(4, Math.round((p.maxRadius * radiusScale) / LIGHTMAP_SCALE));
            int lmRadius = Math.max(4, (rawLmRadius / 4) * 4);
            int lmDiameter = lmRadius * 2;

            String whiteKey = "white_" + lmRadius;
            String colorKey = p.color.getRGB() + "_" + lmRadius;
            BufferedImage whiteTex = lightTextureCache.computeIfAbsent(whiteKey, k -> createLightTexture(lmDiameter, new float[]{0f, 1f}, new Color[]{Color.WHITE, new Color(1.0f, 1.0f, 1.0f, 0f)}));
            BufferedImage colorTex = lightTextureCache.computeIfAbsent(colorKey, k -> createColoredLightTexture(lmDiameter, p.color));

            int cx = (int) Math.round((p.worldX - xLevelOffset) / LIGHTMAP_SCALE);
            int cy = (int) Math.round((p.worldY - yLevelOffset) / LIGHTMAP_SCALE);

            float cutoutAlpha = Math.min(1.0f, life * p.peakIntensity);
            g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.DST_OUT, cutoutAlpha));
            g2d.drawImage(whiteTex, cx - lmRadius, cy - lmRadius, null);

            float tintAlpha = Math.min(0.65f, 0.46f * life * p.peakIntensity);
            g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, tintAlpha));
            g2d.drawImage(colorTex, cx - lmRadius, cy - lmRadius, null);
        }
    }

    private void renderTimeCycleTint(Graphics g) {
        if (ambientDarknessOverridden) return;
        if (timeCycleTintColor.getAlpha() > 0) {
            g.setColor(timeCycleTintColor);
            g.fillRect(0, 0, GAME_WIDTH, GAME_HEIGHT);
        }
    }

    private void renderAllLightSources(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        renderGameObjectLights(g2d, xLevelOffset, yLevelOffset);
        renderEnemyLights(g2d, xLevelOffset, yLevelOffset);
    }

    private void renderGameObjectLights(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        for (GameObject obj : context.getObjectManager().getAllObjects()) {
            if (obj.isAlive() && obj.emitsDynamicLightCutout()) {
                BufferedImage tex = obj.usesLargeLightCutout() ? shopLightTexture : objectLightTexture;
                drawLightSource(g2d, tex, obj.getHitBox(), xLevelOffset, yLevelOffset);
            }
        }
    }

    private void renderEnemyLights(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        if (context.getGameState() != null && context.getGameState().isDarkPhase()) return;
        for (Enemy enemy : context.getEnemyManager().getAllEnemies()) {
            if (enemy.isAlive() && enemy.isVisible()) drawLightSource(g2d, enemyLightTexture, enemy.getHitBox(), xLevelOffset, yLevelOffset);
        }
    }

    /**
     * Draws a pre-rendered light cutout texture onto the low-resolution lightmap at 1:1 scale.
     *
     * @param g2d          The graphics context of the lightmap buffer.
     * @param texture      The pre-rendered light texture to draw.
     * @param hitbox       The world-space hitbox of the entity or object emitting the light.
     * @param xLevelOffset The horizontal camera offset in world pixels.
     * @param yLevelOffset The vertical camera offset in world pixels.
     */
    private void drawLightSource(Graphics2D g2d, BufferedImage texture, Rectangle2D.Double hitbox, int xLevelOffset, int yLevelOffset) {
        int x = (int) ((hitbox.getCenterX() - xLevelOffset) / LIGHTMAP_SCALE - texture.getWidth() / 2.0);
        int y = (int) ((hitbox.getCenterY() - yLevelOffset) / LIGHTMAP_SCALE - texture.getHeight() / 2.0);
        g2d.drawImage(texture, x, y, null);
    }

    /**
     * Renders cosmetic bloom overlays for light-emitting game objects on top of the main lighting pass.
     *
     * @param g2d          The main screen graphics context.
     * @param xLevelOffset The horizontal camera offset.
     * @param yLevelOffset The vertical camera offset.
     */
    private void glowObjects(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        candleFilter(g2d, xLevelOffset, yLevelOffset);
        tableFilter(g2d, xLevelOffset, yLevelOffset);
        shopFilter(g2d, xLevelOffset, yLevelOffset);
        renderDynamicMetadataLights(g2d, xLevelOffset, yLevelOffset);
        renderTransientCombatHalos(g2d, xLevelOffset, yLevelOffset);
    }

    private void renderTransientCombatHalos(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        if (transientLights.isEmpty()) return;
        Composite original = g2d.getComposite();
        for (int i = 0; i < transientLights.size(); i++) {
            TransientLightPulse p = transientLights.get(i);
            float progress = (float) p.tick / p.maxTicks;
            float life = (float) Math.pow(1.0 - progress, 1.7);
            float alpha = Math.min(0.55f, 0.44f * life * p.peakIntensity);
            if (alpha <= 0.02f) continue;

            int screenX = (int) Math.round(p.worldX - xLevelOffset);
            int screenY = (int) Math.round(p.worldY - yLevelOffset);
            int drawRadius = Math.max(12, Math.round(p.maxRadius * 0.62f * (0.65f + 0.35f * progress)));
            int quantizedR = Math.max(12, (drawRadius / 8) * 8);
            String key = p.color.getRGB() + "_" + quantizedR;
            BufferedImage haloTex = dynamicHaloCache.computeIfAbsent(key, k -> createDynamicHaloTexture(quantizedR * 2, p.color));

            g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            g2d.drawImage(haloTex, screenX - drawRadius, screenY - drawRadius, drawRadius * 2, drawRadius * 2, null);
        }
        g2d.setComposite(original);
    }

    private void renderDynamicMetadataLights(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        float baseStrength = getSmoothGlowAlpha();
        if (baseStrength <= 0.01f) return;

        Level currentLevel = context.getLevelManager().getCurrentLevel();
        if (currentLevel == null || currentLevel.getRoomData() == null) return;
        List<LightMetadata> lights = currentLevel.getRoomData().getLights();
        if (lights == null || lights.isEmpty()) return;

        Composite originalComposite = g2d.getComposite();
        for (LightMetadata light : lights) {
            String mode = light.getFlicker();
            if (mode == null || mode.isBlank() || light.getColor() == null) continue;

            int screenX = (int) Math.round((light.getX() + 0.5) * TILES_SIZE) - xLevelOffset;
            int screenY = (int) Math.round((light.getY() + 0.5) * TILES_SIZE) - yLevelOffset;
            int baseRadius = Math.max(8, (int) (light.getRadius() * SCALE * 0.72));
            if (screenX + baseRadius < -32 || screenX - baseRadius > GAME_WIDTH + 32 || screenY + baseRadius < -32 || screenY - baseRadius > GAME_HEIGHT + 32) {
                continue;
            }

            Color lightColor;
            try {
                lightColor = Color.decode(light.getColor().trim());
            } catch (NumberFormatException e) {
                continue;
            }

            double phase = (light.getX() * 1.73 + light.getY() * 2.41);
            double t = pulseTimer + phase;
            double scaleMod;
            float alphaMod;

            switch (mode.trim().toUpperCase()) {
                case "FIRE" -> {
                    double wave = Math.sin(t * 3.1) * 0.55 + Math.sin(t * 7.3 + 0.8) * 0.30 + Math.cos(t * 11.7) * 0.15;
                    scaleMod = 1.0 + wave * 0.085;
                    alphaMod = (float) (0.44 + wave * 0.10);
                }
                case "TORCH" -> {
                    double wave = Math.sin(t * 4.2) * 0.55 + Math.sin(t * 9.1 + 1.4) * 0.30 + Math.cos(t * 13.3) * 0.15;
                    scaleMod = 1.0 + wave * 0.075;
                    alphaMod = (float) (0.42 + wave * 0.09);
                }
                case "CANDLE" -> {
                    double wave = Math.sin(t * 2.4) * 0.60 + Math.sin(t * 5.7 + 0.5) * 0.40;
                    scaleMod = 1.0 + wave * 0.045;
                    alphaMod = (float) (0.36 + wave * 0.07);
                }
                case "LANTERN" -> {
                    double wave = Math.sin(t * 1.25);
                    scaleMod = 1.0 + wave * 0.035;
                    alphaMod = (float) (0.34 + wave * 0.05);
                }
                case "PULSE" -> {
                    double wave = Math.sin(t * 0.95);
                    scaleMod = 1.0 + wave * 0.08;
                    alphaMod = (float) (0.34 + wave * 0.11);
                }
                default -> {
                    continue;
                }
            }

            float finalAlpha = (float) Math.max(0.02, Math.min(0.85, baseStrength * alphaMod * light.getIntensityValue()));
            int quantizedRadius = Math.max(12, (baseRadius / 8) * 8);
            String key = lightColor.getRGB() + "_" + quantizedRadius;
            BufferedImage haloTex = dynamicHaloCache.computeIfAbsent(key, k -> createDynamicHaloTexture(quantizedRadius * 2, lightColor));

            int drawDiameter = Math.max(8, (int) Math.round(baseRadius * 2.0 * scaleMod));
            g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, finalAlpha));
            g2d.drawImage(haloTex, screenX - drawDiameter / 2, screenY - drawDiameter / 2, drawDiameter, drawDiameter, null);
        }
        g2d.setComposite(originalComposite);
    }

    private void candleFilter(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        float glowAlpha = getSmoothGlowAlpha();
        if (glowAlpha <= 0.01f) return;

        float breath = (float) (0.93 + 0.07 * Math.sin(pulseTimer));
        int diameter = (int) (88 * SCALE);
        List<Candle> candles = context.getObjectManager().getObjects(Candle.class);
        Composite originalComposite = g2d.getComposite();
        g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, glowAlpha * breath));

        for (Candle candle : candles) {
            if (!candle.isAlive()) continue;
            int spriteX = (int) candle.getHitBox().x - candle.getXOffset() - xLevelOffset;
            int spriteY = (int) candle.getHitBox().y - candle.getYOffset() - yLevelOffset;
            int lanternX = spriteX + (int) (7.5 * SCALE);
            int lanternY = spriteY + (int) (31.0 * SCALE);

            g2d.drawImage(lanternHaloTexture, lanternX - diameter / 2, lanternY - diameter / 2, diameter, diameter, null);
        }
        g2d.setComposite(originalComposite);
    }

    private void tableFilter(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        float glowAlpha = getSmoothGlowAlpha();
        if (glowAlpha <= 0.01f) return;

        float breath = (float) (0.93 + 0.07 * Math.sin(pulseTimer));
        int diameter = (int) (52 * SCALE);
        List<Table> tables = context.getObjectManager().getObjects(Table.class);
        Composite originalComposite = g2d.getComposite();
        g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, glowAlpha * breath));

        for (Table table : tables) {
            if (!table.isAlive()) continue;
            int spriteX = (int) table.getHitBox().x - table.getXOffset() - xLevelOffset;
            int spriteY = (int) table.getHitBox().y - table.getYOffset() - yLevelOffset + (int) (1 * SCALE);
            int lanternX = spriteX + (int) (52.5 * SCALE);
            int lanternY = spriteY + (int) (23.0 * SCALE);

            g2d.drawImage(lanternHaloTexture, lanternX - diameter / 2, lanternY - diameter / 2, diameter, diameter, null);
        }
        g2d.setComposite(originalComposite);
    }

    private void shopFilter(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        float glowAlpha = getSmoothGlowAlpha();
        if (glowAlpha <= 0.01f) return;

        float breath = (float) (0.93 + 0.07 * Math.sin(pulseTimer));
        int lanternDiameter = (int) (44 * SCALE);
        List<Shop> shops = context.getObjectManager().getObjects(Shop.class);
        Composite originalComposite = g2d.getComposite();
        g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, glowAlpha * breath));

        for (Shop shop : shops) {
            if (!shop.isAlive()) continue;
            int shopX = (int) shop.getHitBox().x - shop.getXOffset() - xLevelOffset;
            int shopY = (int) shop.getHitBox().y - shop.getYOffset() - yLevelOffset + (int) (5 * SCALE);

            int leftLanternX = shopX + (int) (9 * SCALE);
            int rightLanternX = shopX + (int) (136 * SCALE);
            int lanternY = shopY + (int) (53 * SCALE);

            g2d.drawImage(lanternHaloTexture, leftLanternX - lanternDiameter / 2, lanternY - lanternDiameter / 2, lanternDiameter, lanternDiameter, null);
            g2d.drawImage(lanternHaloTexture, rightLanternX - lanternDiameter / 2, lanternY - lanternDiameter / 2, lanternDiameter, lanternDiameter, null);
        }
        g2d.setComposite(originalComposite);
    }

    /**
     * Calculates an oscillating alpha value for cosmetic glows based on the time of day.
     * This makes glows fade during the day and brighten at night in a natural, cyclical pattern.
     * <p>
     * <b>Flow:</b>
     * <ol>
     *     <li><b>Cosine Wave:</b> The function uses {@code Math.cos(currentTimeOfDay * 2 * Math.PI)}.
     *     As {@code currentTimeOfDay} goes from 0.0 (midnight) to 1.0 (next midnight), the input to the cosine function goes from 0 to 2π, completing one full wave.
     *     The cosine function naturally returns a value in the range [-1.0, 1.0]. It is at its peak (+1.0) at the start/end (midnight) and at its trough (-1.0) in the middle (noon).</li>
     *     <li><b>Normalization:</b> The cosine output of [-1.0, 1.0] is normalized to the range [0.0, 1.0] using the formula {@code (cos + 1) / 2.0}.
     *     This maps -1.0 to 0.0 (noon, minimum glow) and +1.0 to 1.0 (midnight, maximum glow).</li>
     *     <li><b>Linear Interpolation (Lerp):</b> Finally, this normalized [0.0, 1.0] value is mapped to the desired
     *     alpha range from {@link #MIN_CANDLE_GLOW_ALPHA} to {@link #MAX_CANDLE_GLOW_ALPHA} using {@code min + normalized * (max - min)}.</li>
     * </ol>
     *
     * @return A float alpha value between {@link #MIN_CANDLE_GLOW_ALPHA} and {@link #MAX_CANDLE_GLOW_ALPHA}.
     */
    private float getSmoothGlowAlpha() {
        float intensity = getArtificialLightIntensity();
        return MIN_CANDLE_GLOW_ALPHA + intensity * (MAX_CANDLE_GLOW_ALPHA - MIN_CANDLE_GLOW_ALPHA);
    }

    // Ambient
    /**
     * Immediately synchronizes ambient darkness and tint with the current time of day.
     * Used after a time-skip when resting.
     */
    public void snapToTimeCycle(TimeCycleManager timeManager) {
        calculateTimeCycleEffects(timeManager);
        if (!ambientDarknessOverridden) {
            this.currentAmbientAlpha = this.ambientAlpha;
            this.ambientDarkness = new Color(0, 0, 0, currentAmbientAlpha);
        }
    }

    /**
     * Forces the ambient darkness to a specific level, ignoring the day-night cycle.
     * This override remains in effect until {@link #releaseAmbientDarkness()} is called.
     *
     * @param darkness The alpha value (0-255) to lock the ambient darkness to.
     */
    public void overrideAmbientDarkness(int darkness) {
        this.ambientDarknessOverridden = true;
        this.isFadingBack = false;
        this.ambientAlpha = darkness;
        this.currentAmbientAlpha = darkness;
    }

    /**
     * Releases a temporary override on ambient darkness.
     * If the player is currently inside an interior, restores the standard interior lighting instead of outdoor day/night tinting.
     */
    public void releaseAmbientDarkness() {
        if (context != null && context.getInteriorManager() != null && context.getInteriorManager().isInterior()) {
            overrideAmbientDarkness(150);
            return;
        }
        this.ambientDarknessOverridden = false;
    }

    private int interpolate(int start, int end, float progress) {
        return (int) (start + (end - start) * progress);
    }

    /**
     * Linearly interpolates between two {@link Color} objects, component by component (R, G, B).
     *
     * @param c1       The starting color.
     * @param c2       The ending color.
     * @param progress The interpolation progress (0.0 to 1.0).
     * @return The newly interpolated {@link Color}.
     */
    private Color interpolateColor(Color c1, Color c2, float progress) {
        int r = (int) (c1.getRed() + (c2.getRed() - c1.getRed()) * progress);
        int g = (int) (c1.getGreen() + (c2.getGreen() - c1.getGreen()) * progress);
        int b = (int) (c1.getBlue() + (c2.getBlue() - c1.getBlue()) * progress);
        return new Color(r, g, b);
    }

    public void setCurrentAmbientAlpha(int currentAmbientAlpha) {
        this.currentAmbientAlpha = currentAmbientAlpha;
        if (!ambientDarknessOverridden) {
            this.isFadingBack = true;
            this.fadeBackAnimTick = 0;
        }
    }

    public void invalidateStaticRoomLights() {
        this.cachedStaticLevel = null;
    }

    /**
     * Resets all lighting states, flash timers, and cached room light maps back to their default values.
     */
    public void reset() {
        releaseAmbientDarkness();
        if (!ambientDarknessOverridden) {
            this.ambientAlpha = 130;
            this.currentAmbientAlpha = 130;
        }
        this.isFadingBack = false;
        this.fadeBackAnimTick = 0;
        this.cachedStaticLevel = null;
        this.transientLights.clear();
    }
}