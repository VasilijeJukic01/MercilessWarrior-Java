package platformer.model.levels.render;

import platformer.model.levels.Level;
import platformer.model.levels.LevelObjectManager;
import platformer.model.levels.PlacedDecoration;
import platformer.model.levels.metadata.DecorationMetadata;
import platformer.utils.ImageUtils;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static platformer.constants.Constants.*;

/**
 * Handles rendering of list-based level decorations, pre-baked high-res spatial transforms, and wind-driven procedural sway.
 */
public class DecorationRenderer {

    private static final int MAX_TRANSFORMED_CACHE = 256;

    private final LevelObjectManager levelObjectManager;
    private final Map<String, BufferedImage> transformedCache = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> eldest) {
            return size() > MAX_TRANSFORMED_CACHE;
        }
    };
    private final BufferedImage underGlowTexture;
    private double swayTime = 0.0;
    private float windIntensity = 0.12f;

    public DecorationRenderer(LevelObjectManager levelObjectManager) {
        this.levelObjectManager = levelObjectManager;
        this.underGlowTexture = createUnderGlowTexture(scale(96));
    }

    private BufferedImage createUnderGlowTexture(int diameter) {
        int d = Math.max(4, diameter);
        BufferedImage tex = ImageUtils.createCompatibleImage(d, d);
        Graphics2D g2d = tex.createGraphics();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        RadialGradientPaint paint = new RadialGradientPaint(
                new Point2D.Float(d / 2.0f, d / 2.0f),
                d / 2.0f,
                new float[]{0.0f, 0.55f, 1.0f},
                new Color[]{new Color(0, 255, 230, 125), new Color(0, 200, 210, 48), new Color(0, 160, 190, 0)}
        );
        g2d.setPaint(paint);
        g2d.fillOval(0, 0, d, d);
        g2d.dispose();
        return tex;
    }

    private String buildTransformKey(String tileset, DecorationMetadata decoMeta, boolean useLively, double rot, double sx, double sy) {
        long qRot = Math.round(rot * 10.0);
        long qSx = Math.round(sx * 100.0);
        long qSy = Math.round(sy * 100.0);
        return tileset + ":" + decoMeta.getId() + "_" + decoMeta.isFlipped() + "_" + useLively + "_" + qRot + "_" + qSx + "_" + qSy;
    }

    private DecorationMetadata lookupMeta(Map<String, Map<String, DecorationMetadata>> decorationSets, String tileset, String id) {
        Map<String, DecorationMetadata> set = decorationSets.get(tileset);
        return (set != null) ? set.get(id) : null;
    }

    public void prewarmLevel(Level level, Map<String, Map<String, DecorationMetadata>> decorationSets, boolean useLively) {
        if (level == null || decorationSets == null) return;

        for (PlacedDecoration deco : level.getDecorations()) {
            String tileset = deco.getResolvedTileset();
            DecorationMetadata decoMeta = lookupMeta(decorationSets, tileset, deco.getId());
            if (decoMeta == null) continue;

            BufferedImage model = levelObjectManager.getModel(decoMeta.getId(), tileset, decoMeta.getFilename(), decoMeta.isFlipped(), useLively);
            if (model == null) continue;

            if (deco.hasCustomTransform() && decoMeta.getSway() == null) {
                int wid = (int) (decoMeta.getWid() / 2.0 * SCALE);
                int hei = (int) (decoMeta.getHei() / 2.0 * SCALE);
                double rot = deco.getRotation();
                double sx = deco.getScaleX();
                double sy = deco.getScaleY();
                String key = buildTransformKey(tileset, decoMeta, useLively, rot, sx, sy);
                transformedCache.computeIfAbsent(key, k -> bakeTransformedImage(model, wid, hei, rot, sx, sy));
            }
        }
    }

    public void updateSway() {
        updateSway(0.12f);
    }

    /**
     * Advances sway animation time and stores the active normalized wind intensity.
     *
     * @param windIntensity Normalized wind intensity in [0.0, 1.0].
     */
    public void updateSway(float windIntensity) {
        this.windIntensity = Math.max(0.0f, Math.min(1.0f, windIntensity));
        double speedMult = 0.85 + this.windIntensity * 2.15;
        swayTime += 0.010 * speedMult;
        if (swayTime > Math.PI * 2000.0) {
            swayTime -= Math.PI * 2000.0;
        }
    }

    public void renderLayer(Graphics g, Level level, Map<String, Map<String, DecorationMetadata>> decorationSets, int xLevelOffset, int yLevelOffset, int layer, boolean useLively) {
        if (decorationSets == null) return;
        List<PlacedDecoration> layerDecos = level.getDecorationsForLayer(layer);
        if (layerDecos.isEmpty()) return;

        double baseTime = swayTime;

        for (int idx = 0; idx < layerDecos.size(); idx++) {
            PlacedDecoration deco = layerDecos.get(idx);
            String tileset = deco.getResolvedTileset();
            DecorationMetadata decoMeta = lookupMeta(decorationSets, tileset, deco.getId());
            if (decoMeta == null) continue;

            int customOffX = (int) (deco.getOffsetX() / 2.0 * SCALE), customOffY = (int) (deco.getOffsetY() / 2.0 * SCALE);
            int offsetX = (int) (decoMeta.getXOffset() / 2.0 * SCALE) + customOffX, offsetY = (int) (decoMeta.getYOffset() / 2.0 * SCALE) + customOffY;
            int wid = (int) (decoMeta.getWid() / 2.0 * SCALE), hei = (int) (decoMeta.getHei() / 2.0 * SCALE);
            int xPos = (TILES_SIZE * deco.getX() - xLevelOffset) + offsetX, yPos = (TILES_SIZE * deco.getY() - yLevelOffset) + offsetY;

            boolean hasCustomTransform = deco.hasCustomTransform();
            double maxScale = hasCustomTransform ? Math.max(1.0, Math.max(Math.abs(deco.getScaleX()), Math.abs(deco.getScaleY()))) : 1.0;

            if (!isVisible(xPos, yPos, (int) (wid * maxScale), (int) (hei * maxScale))) continue;

            BufferedImage model = levelObjectManager.getModel(decoMeta.getId(), tileset, decoMeta.getFilename(), decoMeta.isFlipped(), useLively);
            if (model == null) continue;

            if (deco.isCut()) {
                drawCutStubble(g, model, xPos, yPos, wid, hei);
                continue;
            }

            if (decoMeta.getSway() != null) drawSwaying(g, model, decoMeta, deco, xPos, yPos, wid, hei, baseTime);
            else if (hasCustomTransform) drawCachedTransformed(g, model, tileset, decoMeta, deco, xPos, yPos, wid, hei, useLively);
            else g.drawImage(model, xPos, yPos, wid, hei, null);
        }
    }

    private boolean isVisible(int x, int y, int wid, int hei) {
        return x + wid >= -192 && x <= GAME_WIDTH + 192 && y + hei >= -192 && y <= GAME_HEIGHT + 192;
    }

    private void drawCachedTransformed(Graphics g, BufferedImage model, String tileset, DecorationMetadata decoMeta, PlacedDecoration deco, int xPos, int yPos, int wid, int hei, boolean useLively) {
        double rot = deco.getRotation();
        double sx = deco.getScaleX();
        double sy = deco.getScaleY();

        String key = buildTransformKey(tileset, decoMeta, useLively, rot, sx, sy);
        BufferedImage baked = transformedCache.computeIfAbsent(key, k -> bakeTransformedImage(model, wid, hei, rot, sx, sy));

        int centerX = xPos + wid / 2;
        int centerY = yPos + hei / 2;
        g.drawImage(baked, centerX - baked.getWidth() / 2, centerY - baked.getHeight() / 2, null);
    }

    private BufferedImage bakeTransformedImage(BufferedImage model, int wid, int hei, double rotationDeg, double sx, double sy) {
        double scaledW = wid * Math.abs(sx), scaledH = hei * Math.abs(sy);
        double rads = Math.toRadians(rotationDeg);
        double sin = Math.abs(Math.sin(rads));
        double cos = Math.abs(Math.cos(rads));

        int boundW = Math.max(1, (int) Math.ceil(scaledW * cos + scaledH * sin) + 4);
        int boundH = Math.max(1, (int) Math.ceil(scaledH * cos + scaledW * sin) + 4);

        BufferedImage out = ImageUtils.createCompatibleImage(boundW, boundH);
        Graphics2D g2d = out.createGraphics();
        g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g2d.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        AffineTransform at = new AffineTransform();
        at.translate(boundW / 2.0, boundH / 2.0);
        at.rotate(rads);
        at.scale(sx, sy);
        g2d.setTransform(at);
        g2d.drawImage(model, -wid / 2, -hei / 2, wid, hei, null);
        g2d.dispose();
        return out;
    }

    private void drawSwaying(Graphics g, BufferedImage model, DecorationMetadata decoMeta, PlacedDecoration deco, int xPos, int yPos, int wid, int hei, double baseTime) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.translate(xPos + wid / 2.0, yPos + hei / 2.0);

        if (deco.getRotation() != 0.0) g2d.rotate(Math.toRadians(deco.getRotation()));
        double sx = deco.getScaleX();
        double sy = deco.getScaleY();
        if (sx != 1.0 || sy != 1.0) g2d.scale(sx, sy);

        applySwayAndDraw(g2d, model, decoMeta, wid, hei, deco.getX(), deco.getY(), baseTime, deco.getBend());
        g2d.dispose();
    }

    private void drawCutStubble(Graphics g, BufferedImage model, int xPos, int yPos, int wid, int hei) {
        int srcH = model.getHeight();
        int stubSrcY = (int) (srcH * 0.72);
        int stubDrawY = yPos + (int) (hei * 0.72);
        g.drawImage(model, xPos, stubDrawY, xPos + wid, yPos + hei, 0, stubSrcY, model.getWidth(), srcH, null);
    }

    private void applySwayAndDraw(Graphics2D g2d, BufferedImage model, DecorationMetadata decoMeta, int wid, int hei, int tileX, int tileY, double baseTime, double extraBend) {
        String swayType = decoMeta.getSway();
        if (swayType == null) {
            g2d.drawImage(model, -wid / 2, -hei / 2, wid, hei, null);
            return;
        }

        switch (swayType.toUpperCase()) {
            case "BOTTOM" -> {
                double sway = clampShear(calculateOrganicSway(tileX, tileY, baseTime, 0.075, true, true) + extraBend, 0.44);
                g2d.translate(0, hei / 2.0);
                g2d.shear(sway, 0);
                g2d.drawImage(model, -wid / 2, -hei, wid, hei, null);
            }
            case "BOTTOM_SLOW" -> {
                double sway = clampShear(calculateOrganicSway(tileX, tileY, baseTime * 0.50, 0.026, true, true) + (extraBend * 0.45), 0.18);
                g2d.translate(0, hei / 2.0);
                g2d.shear(sway, 0);
                g2d.drawImage(model, -wid / 2, -hei, wid, hei, null);
            }
            case "TREE_CANOPY" -> drawSplitTopSway(g2d, model, wid, hei, tileX, tileY, baseTime * 0.50, 0.032, 0.58, 0.0, 0.20);
            case "TOP" -> {
                double sway = clampShear(calculateOrganicSway(tileX, tileY, baseTime * 0.65, 0.042, true, false) + extraBend, 0.28);
                g2d.translate(0, -hei / 2.0);
                g2d.shear(sway, 0);
                g2d.drawImage(model, -wid / 2, 0, wid, hei, null);
            }
            case "UNDER_FRINGE" -> drawUnderGrassFringe(g2d, model, decoMeta.getId(), wid, hei, tileX, tileY, baseTime);
            case "TOP_FRINGE" -> drawSplitTopSway(g2d, model, wid, hei, tileX, tileY, baseTime * 0.85, 0.068, 0.62, extraBend, 0.40);
            case "WALL_LEFT" -> drawWallFringe(g2d, model, wid, hei, tileX, tileY, baseTime);
            default -> g2d.drawImage(model, -wid / 2, -hei / 2, wid, hei, null);
        }
    }

    /**
     * Keeps the lower anchored portion rigid while swaying the upper foliage or canopy above the split line.
     */
    private void drawSplitTopSway(Graphics2D g2d, BufferedImage model, int wid, int hei, int tileX, int tileY, double time, double amplitude, double topRatio, double extraBend, double maxShear) {
        int srcW = model.getWidth();
        int srcH = model.getHeight();
        int splitSrcY = (int) Math.round(srcH * topRatio);
        int splitDstY = (int) Math.round(-hei / 2.0 + hei * topRatio);
        int topDrawH = splitDstY + (hei / 2);

        g2d.drawImage(model, -wid / 2, splitDstY, wid / 2, hei / 2, 0, splitSrcY, srcW, srcH, null);

        double sway = clampShear(calculateOrganicSway(tileX, tileY, time, amplitude, true, true) + extraBend, maxShear);
        AffineTransform oldTransform = g2d.getTransform();
        g2d.translate(0, splitDstY);
        g2d.shear(sway, 0);
        g2d.drawImage(model, -wid / 2, -topDrawH, wid / 2, 0, 0, 0, srcW, splitSrcY, null);
        g2d.setTransform(oldTransform);
    }

    /**
     * Keeps the upper 45% (soil and embedded ceiling edge) anchored still, while swaying the lower 55% hanging fringe.
     */
    private void drawUnderGrassFringe(Graphics2D g2d, BufferedImage model, String id, int wid, int hei, int tileX, int tileY, double baseTime) {
        int srcW = model.getWidth();
        int srcH = model.getHeight();
        double anchorRatio = 0.45;
        int splitSrcY = (int) Math.round(srcH * anchorRatio);
        int splitDstY = (int) Math.round(-hei / 2.0 + hei * anchorRatio);

        g2d.drawImage(model, -wid / 2, -hei / 2, wid / 2, splitDstY, 0, 0, srcW, splitSrcY, null);

        double sway = clampShear(calculateOrganicSway(tileX, tileY, baseTime * 0.62, 0.058, true, false), 0.34);
        AffineTransform oldTransform = g2d.getTransform();
        g2d.translate(0, splitDstY);
        g2d.shear(sway, 0);
        g2d.drawImage(model, -wid / 2, 0, wid / 2, hei / 2 - splitDstY, 0, splitSrcY, srcW, srcH, null);
        g2d.setTransform(oldTransform);

        if (id != null && (id.contains("GLOW") || id.contains("SHROOM"))) {
            int hash = (tileX * 73856093) ^ (tileY * 19349663);
            double phase = ((hash & 0xFFFF) / 65535.0) * Math.PI * 2.0;
            float pulse = (float) (0.14 + 0.16 * (0.5 + 0.5 * Math.sin(baseTime * 0.8 + phase)));
            Composite oldComp = g2d.getComposite();
            g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, pulse));
            int glowW = (int) (wid * 0.80);
            int glowH = (int) (hei * 0.80);
            g2d.drawImage(underGlowTexture, -glowW / 2, -glowH / 2, glowW, glowH, null);
            g2d.setComposite(oldComp);
        }
    }

    /**
     * Keeps the wall-attached bark/stone edge static while bobbing protruding vines, ferns, or blossoms.
     */
    private void drawWallFringe(Graphics2D g2d, BufferedImage model, int wid, int hei, int tileX, int tileY, double baseTime) {
        int srcW = model.getWidth();
        int srcH = model.getHeight();
        double anchorRatio = 0.40;
        int splitSrcX = (int) Math.round(srcW * anchorRatio);
        int splitDstX = (int) Math.round(-wid / 2.0 + wid * anchorRatio);

        g2d.drawImage(model, -wid / 2, -hei / 2, splitDstX, hei / 2, 0, 0, splitSrcX, srcH, null);

        double sway = clampShear(calculateOrganicSway(tileX, tileY, baseTime * 0.55, 0.032, false, true), 0.16);
        AffineTransform oldTransform = g2d.getTransform();
        g2d.translate(splitDstX, 0);
        g2d.shear(0, sway);
        g2d.drawImage(model, 0, -hei / 2, wid / 2 - splitDstX, hei / 2, splitSrcX, 0, srcW, srcH, null);
        g2d.setTransform(oldTransform);
    }

    /**
     * Generates wind-responsive organic sway combining dual-harmonic waves, traveling gusts, and directional wind lean.
     */
    private double calculateOrganicSway(int tileX, int tileY, double baseTime, double baseAmplitude, boolean leanWithWind, boolean upward) {
        int hash = (tileX * 73856093) ^ (tileY * 19349663);
        double rand1 = ((hash & 0xFFFF) / 65535.0);
        double rand2 = (((hash >> 8) & 0xFFFF) / 65535.0);
        double rand3 = (((hash >> 16) & 0xFFFF) / 65535.0);

        double speed = 0.70 + rand1 * 0.60;
        double phase = rand2 * Math.PI * 2.0;
        double ampScale = 0.75 + rand3 * 0.45;
        double windAmpMult = 0.85 + windIntensity * 1.95;

        double primaryWave = Math.sin(baseTime * speed + phase);
        double gustWave = Math.sin(baseTime * (speed * 1.65) + phase * 0.5);

        double travelingPhase = (baseTime * 0.42) + (tileX * 0.11);
        double rawGust = Math.sin(travelingPhase);
        double dirSign = leanWithWind ? (upward ? 1.0 : -1.0) : -1.0;
        double gustThreshold = 0.55 - windIntensity * 0.15;
        double rollingGust = 0.0;
        if (rawGust > gustThreshold) {
            double norm = (rawGust - gustThreshold) / Math.max(0.05, 1.0 - gustThreshold);
            rollingGust = dirSign * norm * norm * (baseAmplitude * (1.25 + windIntensity * 2.15));
        }

        double steadyLean = 0.0;
        if (leanWithWind && windIntensity > 0.18f) {
            double leanStrength = (windIntensity - 0.18) / 0.82;
            steadyLean = dirSign * leanStrength * baseAmplitude * 2.10;
        }

        return (primaryWave * 0.7 + gustWave * 0.3) * (baseAmplitude * ampScale * windAmpMult) + rollingGust + steadyLean;
    }

    private double clampShear(double value, double maxAbs) {
        return Math.max(-maxAbs, Math.min(maxAbs, value));
    }
}