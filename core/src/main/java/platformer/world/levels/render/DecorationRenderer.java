package platformer.world.levels.render;

import platformer.world.levels.Level;
import platformer.world.levels.LevelObjectManager;
import platformer.world.levels.PlacedDecoration;
import platformer.world.levels.metadata.DecorationMetadata;
import platformer.shared.utils.ImageUtils;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static platformer.shared.constants.Constants.*;

/**
 * Handles rendering of list-based level decorations, pre-baked high-res spatial transforms,
 * and wind-driven procedural sway using continuous curved ribbons and strict air-gap island slicing.
 */
public class DecorationRenderer {

    private static final int MAX_TRANSFORMED_CACHE = 256;
    private static final double UNDER_ANCHOR_RATIO = 0.45;
    private static final double TOP_FRINGE_RATIO = 0.62;
    private static final int ALPHA_THRESHOLD = 18;

    private record SpriteSwayMetrics(int contentTopY, int contentBottomY, int solidCapEndY, int[] trueAirCuts) { }

    private final LevelObjectManager levelObjectManager;
    private final Map<String, BufferedImage> transformedCache = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> eldest) {
            return size() > MAX_TRANSFORMED_CACHE;
        }
    };
    private final Map<String, SpriteSwayMetrics> swayMetricsCache = new HashMap<>();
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

            if (decoMeta.getSway() != null) drawSwaying(g, model, tileset, decoMeta, deco, xPos, yPos, wid, hei, baseTime, useLively);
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

    private void drawSwaying(Graphics g, BufferedImage model, String tileset, DecorationMetadata decoMeta, PlacedDecoration deco, int xPos, int yPos, int wid, int hei, double baseTime, boolean useLively) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.translate(xPos + wid / 2.0, yPos + hei / 2.0);

        if (deco.getRotation() != 0.0) g2d.rotate(Math.toRadians(deco.getRotation()));
        double sx = deco.getScaleX();
        double sy = deco.getScaleY();
        if (sx != 1.0 || sy != 1.0) g2d.scale(sx, sy);

        double effectiveWid = wid * Math.abs(sx);
        double windDirSign = (sx < 0.0) ? 1.0 : -1.0;
        applySwayAndDraw(g2d, model, tileset, decoMeta, wid, hei, effectiveWid, windDirSign, deco.getX(), deco.getY(), baseTime, deco.getBend(), useLively);
        g2d.dispose();
    }

    private void drawCutStubble(Graphics g, BufferedImage model, int xPos, int yPos, int wid, int hei) {
        int srcH = model.getHeight();
        int stubSrcY = (int) (srcH * 0.72);
        int stubDrawY = yPos + (int) (hei * 0.72);
        g.drawImage(model, xPos, stubDrawY, xPos + wid, yPos + hei, 0, stubSrcY, model.getWidth(), srcH, null);
    }

    private void applySwayAndDraw(Graphics2D g2d, BufferedImage model, String tileset, DecorationMetadata decoMeta, int wid, int hei, double effectiveWid, double windDirSign, int tileX, int tileY, double baseTime, double extraBend, boolean useLively) {
        String swayType = decoMeta.getSway();
        if (swayType == null) {
            g2d.drawImage(model, -wid / 2, -hei / 2, wid, hei, null);
            return;
        }

        switch (swayType.toUpperCase()) {
            case "BOTTOM", "BOTTOM_CURTAIN" -> drawBottomWaveSway(g2d, model, tileset, decoMeta, wid, hei, effectiveWid, windDirSign, tileX, tileY, baseTime, 0.075, extraBend, 0.42, useLively);
            case "BOTTOM_SLOW" -> {
                double sway = clampShear(calculateOrganicSway(tileX, tileY, baseTime * 0.50, 0.026, true, -windDirSign) + (extraBend * 0.45), 0.18);
                g2d.translate(0, hei / 2.0);
                g2d.shear(sway, 0);
                g2d.drawImage(model, -wid / 2, -hei, wid, hei, null);
            }
            case "TREE_CANOPY" -> drawSplitTopSway(g2d, model, wid, hei, windDirSign, tileX, tileY, baseTime * 0.50, 0.032, 0.58, 0.0, 0.20);
            case "TOP", "TOP_CURTAIN" -> drawTopWaveSway(g2d, model, tileset, decoMeta, wid, hei, effectiveWid, windDirSign, tileX, tileY, baseTime * 0.65, 0.052, extraBend, 0.30, useLively);
            case "UNDER_FRINGE", "UNDER_CURTAIN" -> drawUnderGrassFringe(g2d, model, tileset, decoMeta, wid, hei, effectiveWid, windDirSign, tileX, tileY, baseTime, useLively);
            case "TOP_FRINGE", "TOP_FRINGE_CURTAIN" -> drawTopFringeWaveSway(g2d, model, tileset, decoMeta, wid, hei, effectiveWid, windDirSign, tileX, tileY, baseTime * 0.85, 0.068, TOP_FRINGE_RATIO, extraBend, 0.40, useLively);
            case "WALL_LEFT" -> drawWallFringe(g2d, model, wid, hei, tileX, tileY, baseTime);
            default -> g2d.drawImage(model, -wid / 2, -hei / 2, wid, hei, null);
        }
    }

    /**
     * Draws hanging ceiling moss or vines with an auto-detected rigid top cap and continuous multi-band S-wave ribbons.
     * Only slices vertically across strictly empty transparent air gaps between separate hanging strands.
     */
    private void drawTopWaveSway(Graphics2D g2d, BufferedImage model, String tileset, DecorationMetadata decoMeta, int wid, int hei, double effectiveWid, double windDirSign, int tileX, int tileY, double time, double amplitude, double extraBend, double maxShear, boolean useLively) {
        int srcW = model.getWidth();
        int srcH = model.getHeight();
        SpriteSwayMetrics metrics = getOrComputeMetrics(tileset, decoMeta, useLively, model, 0, srcH, true, true, "TOP");

        int anchorSrcY = metrics.solidCapEndY();
        int tipSrcY = metrics.contentBottomY();
        if (tipSrcY <= anchorSrcY + 2) {
            g2d.drawImage(model, -wid / 2, -hei / 2, wid, hei, null);
            return;
        }

        int anchorDstY = mapSrcYToDstY(anchorSrcY, srcH, hei);
        int tipDstY = mapSrcYToDstY(tipSrcY, srcH, hei);

        if (anchorSrcY > 0 && anchorDstY > -hei / 2) {
            g2d.drawImage(model, -wid / 2, -hei / 2, wid / 2, anchorDstY, 0, 0, srcW, anchorSrcY, null);
        }

        int[] cuts = metrics.trueAirCuts();
        int[] dstX = mapSourceCutsToDestX(cuts, srcW, wid);
        int stripCount = cuts.length - 1;
        int bands = (tipDstY - anchorDstY >= scale(28)) ? 6 : 4;

        for (int s = 0; s < stripCount; s++) {
            drawContinuousTopRibbon(g2d, model, cuts[s], cuts[s + 1], dstX[s], dstX[s + 1], anchorSrcY, tipSrcY, anchorDstY, tipDstY, bands, s, stripCount, effectiveWid, windDirSign, tileX, tileY, time, amplitude, extraBend, maxShear, 1.55);
        }
    }

    /**
     * Draws ground-anchored grass or foliage using curved multi-band ribbons and strict air-gap tuft separation.
     */
    private void drawBottomWaveSway(Graphics2D g2d, BufferedImage model, String tileset, DecorationMetadata decoMeta, int wid, int hei, double effectiveWid, double windDirSign, int tileX, int tileY, double time, double amplitude, double extraBend, double maxShear, boolean useLively) {
        int srcW = model.getWidth();
        int srcH = model.getHeight();
        SpriteSwayMetrics metrics = getOrComputeMetrics(tileset, decoMeta, useLively, model, 0, srcH, false, false, "BOT");

        int tipSrcY = metrics.contentTopY();
        int anchorSrcY = metrics.contentBottomY();
        if (anchorSrcY <= tipSrcY + 2) {
            g2d.drawImage(model, -wid / 2, -hei / 2, wid, hei, null);
            return;
        }

        int tipDstY = mapSrcYToDstY(tipSrcY, srcH, hei);
        int anchorDstY = mapSrcYToDstY(anchorSrcY, srcH, hei);

        if (anchorSrcY < srcH && anchorDstY < hei / 2) {
            g2d.drawImage(model, -wid / 2, anchorDstY, wid / 2, hei / 2, 0, anchorSrcY, srcW, srcH, null);
        }

        int[] cuts = metrics.trueAirCuts();
        int[] dstX = mapSourceCutsToDestX(cuts, srcW, wid);
        int stripCount = cuts.length - 1;
        int bands = (anchorDstY - tipDstY >= scale(18)) ? 4 : 3;

        for (int s = 0; s < stripCount; s++) {
            drawContinuousBottomRibbon(g2d, model, cuts[s], cuts[s + 1], dstX[s], dstX[s + 1], tipSrcY, anchorSrcY, tipDstY, anchorDstY, bands, s, stripCount, effectiveWid, windDirSign, tileX, tileY, time, amplitude, extraBend, maxShear, 0.85);
        }
    }

    /**
     * Draws split ground-fringe grass with a rigid soil base and curved flexible blades above the split line.
     */
    private void drawTopFringeWaveSway(Graphics2D g2d, BufferedImage model, String tileset, DecorationMetadata decoMeta, int wid, int hei, double effectiveWid, double windDirSign, int tileX, int tileY, double time, double amplitude, double topRatio, double extraBend, double maxShear, boolean useLively) {
        int srcW = model.getWidth();
        int srcH = model.getHeight();
        int splitSrcY = (int) Math.round(srcH * topRatio);
        int splitDstY = mapSrcYToDstY(splitSrcY, srcH, hei);

        g2d.drawImage(model, -wid / 2, splitDstY, wid / 2, hei / 2, 0, splitSrcY, srcW, srcH, null);

        SpriteSwayMetrics metrics = getOrComputeMetrics(tileset, decoMeta, useLively, model, 0, splitSrcY, false, false, "TFRINGE");
        int tipSrcY = metrics.contentTopY();
        if (splitSrcY <= tipSrcY + 2) {
            g2d.drawImage(model, -wid / 2, -hei / 2, wid / 2, splitDstY, 0, 0, srcW, splitSrcY, null);
            return;
        }

        int tipDstY = mapSrcYToDstY(tipSrcY, srcH, hei);
        int[] cuts = metrics.trueAirCuts();
        int[] dstX = mapSourceCutsToDestX(cuts, srcW, wid);
        int stripCount = cuts.length - 1;
        int bands = (splitDstY - tipDstY >= scale(16)) ? 4 : 3;

        for (int s = 0; s < stripCount; s++) {
            drawContinuousBottomRibbon(g2d, model, cuts[s], cuts[s + 1], dstX[s], dstX[s + 1], tipSrcY, splitSrcY, tipDstY, splitDstY, bands, s, stripCount, effectiveWid, windDirSign, tileX, tileY, time, amplitude, extraBend, maxShear, 0.85);
        }
    }

    /**
     * Keeps the lower anchored portion rigid while swaying the upper canopy cohesively above the split line.
     */
    private void drawSplitTopSway(Graphics2D g2d, BufferedImage model, int wid, int hei, double windDirSign, int tileX, int tileY, double time, double amplitude, double topRatio, double extraBend, double maxShear) {
        int srcW = model.getWidth();
        int srcH = model.getHeight();
        int splitSrcY = (int) Math.round(srcH * topRatio);
        int splitDstY = (int) Math.round(-hei / 2.0 + hei * topRatio);
        int topDrawH = splitDstY + (hei / 2);

        g2d.drawImage(model, -wid / 2, splitDstY, wid / 2, hei / 2, 0, splitSrcY, srcW, srcH, null);

        double sway = clampShear(calculateOrganicSway(tileX, tileY, time, amplitude, true, -windDirSign) + extraBend, maxShear);
        AffineTransform oldTransform = g2d.getTransform();
        g2d.translate(0, splitDstY);
        g2d.shear(sway, 0);
        g2d.drawImage(model, -wid / 2, -topDrawH, wid / 2, 0, 0, 0, srcW, splitSrcY, null);
        g2d.setTransform(oldTransform);
    }

    /**
     * Keeps the upper ceiling edge rigid while bending the hanging moss fringe below as a seamless S-wave ribbon.
     */
    private void drawUnderGrassFringe(Graphics2D g2d, BufferedImage model, String tileset, DecorationMetadata decoMeta, int wid, int hei, double effectiveWid, double windDirSign, int tileX, int tileY, double baseTime, boolean useLively) {
        int srcW = model.getWidth();
        int srcH = model.getHeight();
        int splitSrcY = (int) Math.round(srcH * UNDER_ANCHOR_RATIO);
        int splitDstY = mapSrcYToDstY(splitSrcY, srcH, hei);

        g2d.drawImage(model, -wid / 2, -hei / 2, wid / 2, splitDstY, 0, 0, srcW, splitSrcY, null);

        SpriteSwayMetrics metrics = getOrComputeMetrics(tileset, decoMeta, useLively, model, splitSrcY, srcH, true, false, "UNDER");
        int tipSrcY = metrics.contentBottomY();
        if (tipSrcY > splitSrcY + 2) {
            int tipDstY = mapSrcYToDstY(tipSrcY, srcH, hei);
            int[] cuts = metrics.trueAirCuts();
            int[] dstX = mapSourceCutsToDestX(cuts, srcW, wid);
            int stripCount = cuts.length - 1;
            int bands = (tipDstY - splitDstY >= scale(20)) ? 5 : 3;

            for (int s = 0; s < stripCount; s++) {
                drawContinuousTopRibbon(g2d, model, cuts[s], cuts[s + 1], dstX[s], dstX[s + 1], splitSrcY, tipSrcY, splitDstY, tipDstY, bands, s, stripCount, effectiveWid, windDirSign, tileX, tileY, baseTime * 0.62, 0.062, 0.0, 0.34, 1.45);
            }
        }

        String id = decoMeta.getId();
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
     * Draws a top-anchored hanging strip as N continuously joined sheared horizontal bands with zero vertical seams.
     */
    private void drawContinuousTopRibbon(Graphics2D g2d, BufferedImage model, int srcX0, int srcX1, int dstX0, int dstX1, int anchorSrcY, int tipSrcY, int anchorDstY, int tipDstY, int bands, int stripIdx, int stripCount, double effectiveWid, double windDirSign, int tileX, int tileY, double time, double amplitude, double extraBend, double maxShear, double phaseLag) {
        int bendDstH = tipDstY - anchorDstY;
        if (bendDstH <= 1 || srcX1 <= srcX0 || dstX1 <= dstX0) return;

        int[] sy = new int[bands + 1];
        int[] dy = new int[bands + 1];
        double[] dx = new double[bands + 1];

        double extraBendPx = extraBend * bendDstH;
        for (int k = 0; k <= bands; k++) {
            double v = k / (double) bands;
            sy[k] = anchorSrcY + (int) Math.round(v * (tipSrcY - anchorSrcY));
            dy[k] = anchorDstY + (int) Math.round(v * bendDstH);
            if (k == 0) {
                dx[k] = 0.0;
            }
            else {
                double shear = clampShear(calculateRibbonShear(tileX, tileY, stripIdx, stripCount, effectiveWid, time, amplitude, windDirSign, v * phaseLag), maxShear);
                dx[k] = (shear * bendDstH + extraBendPx) * (v * v);
            }
        }

        for (int k = 0; k < bands; k++) {
            int bh = dy[k + 1] - dy[k];
            if (bh <= 0 || sy[k + 1] <= sy[k]) continue;
            double bandShear = (dx[k + 1] - dx[k]) / (double) bh;
            AffineTransform old = g2d.getTransform();
            g2d.translate(dx[k], dy[k]);
            g2d.shear(bandShear, 0.0);
            g2d.drawImage(model, dstX0, 0, dstX1, bh, srcX0, sy[k], srcX1, sy[k + 1], null);
            g2d.setTransform(old);
        }
    }

    /**
     * Draws a bottom-anchored grass or foliage strip as N continuously joined sheared horizontal bands.
     */
    private void drawContinuousBottomRibbon(Graphics2D g2d, BufferedImage model, int srcX0, int srcX1, int dstX0, int dstX1, int tipSrcY, int anchorSrcY, int tipDstY, int anchorDstY, int bands, int stripIdx, int stripCount, double effectiveWid, double windDirSign, int tileX, int tileY, double time, double amplitude, double extraBend, double maxShear, double phaseLag) {
        int bendDstH = anchorDstY - tipDstY;
        if (bendDstH <= 1 || srcX1 <= srcX0 || dstX1 <= dstX0) return;

        int[] sy = new int[bands + 1];
        int[] dy = new int[bands + 1];
        double[] dx = new double[bands + 1];

        double extraBendPx = -extraBend * bendDstH;
        for (int k = 0; k <= bands; k++) {
            double topFrac = k / (double) bands;
            double v = 1.0 - topFrac;
            sy[k] = tipSrcY + (int) Math.round(topFrac * (anchorSrcY - tipSrcY));
            dy[k] = tipDstY + (int) Math.round(topFrac * bendDstH);
            if (k == bands) {
                dx[k] = 0.0;
            }
            else {
                double shear = clampShear(calculateRibbonShear(tileX, tileY, stripIdx, stripCount, effectiveWid, time, amplitude, windDirSign, v * phaseLag), maxShear);
                dx[k] = (shear * bendDstH + extraBendPx) * (v * v);
            }
        }

        for (int k = 0; k < bands; k++) {
            int bh = dy[k + 1] - dy[k];
            if (bh <= 0 || sy[k + 1] <= sy[k]) continue;
            double bandShear = (dx[k + 1] - dx[k]) / (double) bh;
            AffineTransform old = g2d.getTransform();
            g2d.translate(dx[k], dy[k]);
            g2d.shear(bandShear, 0.0);
            g2d.drawImage(model, dstX0, 0, dstX1, bh, srcX0, sy[k], srcX1, sy[k + 1], null);
            g2d.setTransform(old);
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

        double sway = clampShear(calculateOrganicSway(tileX, tileY, baseTime * 0.55, 0.032, false, -1.0), 0.16);
        AffineTransform oldTransform = g2d.getTransform();
        g2d.translate(splitDstX, 0);
        g2d.shear(0, sway);
        g2d.drawImage(model, 0, -hei / 2, wid / 2 - splitDstX, hei / 2, splitSrcX, 0, srcW, srcH, null);
        g2d.setTransform(oldTransform);
    }

    private SpriteSwayMetrics getOrComputeMetrics(String tileset, DecorationMetadata decoMeta, boolean useLively, BufferedImage model, int regionStartY, int regionEndY, boolean anchorAtTop, boolean detectSolidCap, String regionTag) {
        String key = tileset + ":" + decoMeta.getId() + "_" + decoMeta.isFlipped() + "_" + useLively + "_" + regionTag;
        return swayMetricsCache.computeIfAbsent(key, k -> analyzeSpriteMetrics(model, regionStartY, regionEndY, anchorAtTop, detectSolidCap));
    }

    /**
     * Scans a sprite once to find painted vertical bounds, any continuous solid top cap to hold rigid,
     * and strictly transparent vertical air channels separating independent strands or tufts.
     */
    private SpriteSwayMetrics analyzeSpriteMetrics(BufferedImage model, int regionStartY, int regionEndY, boolean anchorAtTop, boolean detectSolidCap) {
        int srcW = model.getWidth();
        int srcH = model.getHeight();
        int y0 = Math.max(0, Math.min(srcH - 1, regionStartY));
        int y1 = Math.max(y0 + 1, Math.min(srcH, regionEndY));

        int contentTop = y1;
        int contentBottom = y0;
        int minOpaqueX = srcW;
        int maxOpaqueX = -1;
        int[] rowOpaqueCount = new int[srcH];

        for (int y = y0; y < y1; y++) {
            int count = 0;
            for (int x = 0; x < srcW; x++) {
                int alpha = (model.getRGB(x, y) >>> 24) & 0xFF;
                if (alpha > ALPHA_THRESHOLD) {
                    count++;
                    if (x < minOpaqueX) minOpaqueX = x;
                    if (x > maxOpaqueX) maxOpaqueX = x;
                }
            }
            rowOpaqueCount[y] = count;
            if (count > 0) {
                if (y < contentTop) contentTop = y;
                if (y + 1 > contentBottom) contentBottom = y + 1;
            }
        }

        if (contentTop >= contentBottom || maxOpaqueX <= minOpaqueX) {
            return new SpriteSwayMetrics(y0, y1, y0, new int[]{0, srcW});
        }

        int paintedW = maxOpaqueX - minOpaqueX + 1;
        int paintedH = contentBottom - contentTop;
        int solidCapEndY = contentTop;

        if (detectSolidCap && anchorAtTop && paintedH >= 12) {
            int maxCapY = contentTop + (int) Math.round(paintedH * 0.34);
            int denseThreshold = (int) Math.round(paintedW * 0.52);
            int y = contentTop;
            while (y < maxCapY && rowOpaqueCount[y] < denseThreshold) {
                y++;
            }
            if (y < maxCapY) {
                int capScan = y;
                while (capScan < maxCapY && rowOpaqueCount[capScan] >= denseThreshold) {
                    capScan++;
                }
                if (capScan > y + 2) {
                    solidCapEndY = capScan;
                }
            }
        }

        int swayY0 = anchorAtTop ? solidCapEndY : contentTop;
        int swayY1 = contentBottom;
        int[] airCuts = findStrictAirGapCuts(model, srcW, minOpaqueX, maxOpaqueX, swayY0, swayY1);
        return new SpriteSwayMetrics(contentTop, contentBottom, solidCapEndY, airCuts);
    }

    /**
     * Locates vertical cuts ONLY where genuinely empty transparent columns separate distinct islands of foliage.
     */
    private int[] findStrictAirGapCuts(BufferedImage model, int srcW, int minOpaqueX, int maxOpaqueX, int y0, int y1) {
        int paintedW = maxOpaqueX - minOpaqueX + 1;
        if (paintedW < 18 || y1 <= y0 + 2) {
            return new int[]{0, srcW};
        }

        boolean[] emptyCol = new boolean[srcW];
        for (int x = minOpaqueX; x <= maxOpaqueX; x++) {
            boolean empty = true;
            for (int y = y0; y < y1; y++) {
                if (((model.getRGB(x, y) >>> 24) & 0xFF) > ALPHA_THRESHOLD) {
                    empty = false;
                    break;
                }
            }
            emptyCol[x] = empty;
        }

        int minIslandW = Math.max(6, paintedW / 6);
        int[] tempCuts = new int[6];
        int count = 0;
        tempCuts[count++] = 0;

        int lastCutX = minOpaqueX;
        int x = minOpaqueX;
        while (x <= maxOpaqueX && count < 5) {
            if (!emptyCol[x]) {
                x++;
                continue;
            }
            int gapStart = x;
            while (x <= maxOpaqueX && emptyCol[x]) {
                x++;
            }
            int gapEnd = x - 1;
            int gapMid = (gapStart + gapEnd) / 2;

            if (gapMid - lastCutX >= minIslandW && maxOpaqueX - gapMid >= minIslandW) {
                tempCuts[count++] = gapMid;
                lastCutX = gapMid;
            }
        }

        tempCuts[count++] = srcW;
        int[] result = new int[count];
        System.arraycopy(tempCuts, 0, result, 0, count);
        return result;
    }

    private int mapSrcYToDstY(int srcY, int srcH, int hei) {
        return -hei / 2 + (int) Math.round((srcY / (double) srcH) * hei);
    }

    private int[] mapSourceCutsToDestX(int[] srcCuts, int srcW, int wid) {
        int[] dst = new int[srcCuts.length];
        dst[0] = -wid / 2;
        dst[srcCuts.length - 1] = wid / 2;
        for (int i = 1; i < srcCuts.length - 1; i++) {
            dst[i] = -wid / 2 + (int) Math.round((srcCuts[i] / (double) srcW) * wid);
        }
        return dst;
    }

    /**
     * Computes horizontal wave shear for a ribbon depth point with phase lag along the length of the foliage.
     */
    private double calculateRibbonShear(int tileX, int tileY, int stripIdx, int stripCount, double effectiveWid, double baseTime, double baseAmplitude, double windDirSign, double depthPhaseLag) {
        int hash = (tileX * 73856093) ^ (tileY * 19349663) ^ (stripIdx * 0x9E3779B9);
        double rand1 = ((hash & 0xFFFF) / 65535.0);
        double rand2 = (((hash >> 8) & 0xFFFF) / 65535.0);
        double rand3 = (((hash >> 16) & 0xFFFF) / 65535.0);

        double speed = 0.72 + rand1 * 0.56;
        double baseTilePhase = ((tileX * 0.73 + tileY * 1.19) % (Math.PI * 2.0));
        double phase = baseTilePhase + (stripIdx * 2.35) + (rand2 - 0.5) * 1.10;
        double ampScale = 0.80 + rand3 * 0.40;
        double windAmpMult = 0.90 + windIntensity * 1.85;

        double primaryWave = Math.sin(baseTime * speed + phase - depthPhaseLag);
        double gustWave = Math.sin(baseTime * (speed * 1.68) + phase * 0.55 - depthPhaseLag * 1.35);

        double stripTileX = tileX + (stripIdx / (double) Math.max(1, stripCount)) * Math.max(1.0, effectiveWid / (double) TILES_SIZE);
        double travelingPhase = (baseTime * 0.42) + (stripTileX * 0.14) - depthPhaseLag * 0.45;
        double rawGust = Math.sin(travelingPhase);
        double gustThreshold = 0.55 - windIntensity * 0.15;
        double rollingGust = 0.0;
        if (rawGust > gustThreshold) {
            double norm = (rawGust - gustThreshold) / Math.max(0.05, 1.0 - gustThreshold);
            rollingGust = windDirSign * norm * norm * (baseAmplitude * (1.25 + windIntensity * 2.10));
        }

        double steadyLean = 0.0;
        if (windIntensity > 0.18f) {
            double leanStrength = (windIntensity - 0.18) / 0.82;
            steadyLean = windDirSign * leanStrength * baseAmplitude * 2.05;
        }

        return (primaryWave * 0.7 + gustWave * 0.3) * (baseAmplitude * ampScale * windAmpMult) + rollingGust + steadyLean;
    }

    /**
     * Generates wind-responsive organic sway for cohesive single-piece decorations such as tree canopies and bushes.
     */
    private double calculateOrganicSway(int tileX, int tileY, double baseTime, double baseAmplitude, boolean leanWithWind, double dirSign) {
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