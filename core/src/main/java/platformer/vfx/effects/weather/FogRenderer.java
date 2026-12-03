package platformer.vfx.effects.weather;

import platformer.shared.utils.ImageUtils;

import java.awt.*;
import java.awt.image.BufferedImage;

import static platformer.shared.constants.Constants.GAME_HEIGHT;
import static platformer.shared.constants.Constants.GAME_WIDTH;
import static platformer.shared.constants.Constants.SCALE;

/**
 * Renders layered, counter-drifting domain-warped FBM mist sheets split across a far background pass
 * (behind terrain) and a near foreground pass (in front of terrain and decorations).
 */
public class FogRenderer {

    private static final int FOG_TEX_W = 512;
    private static final int FOG_TEX_H = 256;

    private final BufferedImage fogSheetA;
    private final BufferedImage fogSheetB;
    private final BufferedImage fogGroundBlanket;

    private double fogScrollA = 0.0;
    private double fogScrollB = 0.0;
    private double fogScrollC = 0.0;
    private double fogPulsePhase = 0.0;

    public FogRenderer() {
        this.fogSheetA = bakeDomainWarpedFogSheet(FOG_TEX_W, FOG_TEX_H, 1337, false, new Color(150, 198, 202), new Color(232, 248, 250));
        this.fogSheetB = bakeDomainWarpedFogSheet(FOG_TEX_W, FOG_TEX_H, 7919, false, new Color(62, 132, 136), new Color(180, 232, 228));
        this.fogGroundBlanket = bakeDomainWarpedFogSheet(FOG_TEX_W, FOG_TEX_H, 4211, true, new Color(75, 152, 154), new Color(205, 245, 242));
    }

    /**
     * Advances horizontal mist drift and subtle breathing phase, scaled by current wind intensity.
     *
     * @param windIntensity Normalized wind intensity in [0.0, 1.0].
     */
    public void update(float windIntensity) {
        double windMult = 1.0 + Math.max(0.0f, windIntensity) * 1.65;
        fogScrollA += 0.032 * SCALE * windMult;
        fogScrollB -= 0.044 * SCALE * (0.75 + windMult * 0.45);
        fogScrollC += 0.056 * SCALE * windMult;
        fogPulsePhase += 0.0014;
        if (fogPulsePhase > Math.PI * 200.0) {
            fogPulsePhase -= Math.PI * 200.0;
        }
    }

    /**
     * Renders two counter-drifting distant mist layers behind terrain, biome tint, and decorations.
     *
     * @param g            The graphics context.
     * @param xLevelOffset Horizontal camera offset in world pixels.
     * @param yLevelOffset Vertical camera offset in world pixels.
     * @param fogDensity   Normalized background mist density.
     */
    public void renderBackground(Graphics g, int xLevelOffset, int yLevelOffset, float fogDensity) {
        if (fogDensity <= 0.01f) return;

        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

        float breath = (float) (0.92 + 0.08 * Math.sin(fogPulsePhase));
        float strength = Math.min(1.50f, fogDensity * breath);

        int tileW1 = (int) (420 * SCALE);
        int tileH1 = (int) (230 * SCALE);
        drawTiledFogSheet(g2d, fogSheetA, xLevelOffset * 0.34 + fogScrollA, yLevelOffset * 0.28, tileW1, tileH1, Math.min(0.84f, 0.72f * strength));

        int blanketW = (int) (460 * SCALE);
        int blanketH = (int) (GAME_HEIGHT * 0.78);
        int blanketY = GAME_HEIGHT - blanketH + (int) (Math.sin(fogPulsePhase * 1.1) * 8 * SCALE);
        float horizonAlpha = Math.min(0.76f, 0.56f * strength);
        g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, horizonAlpha));
        int startX = -Math.floorMod((int) Math.round(xLevelOffset * 0.52 - fogScrollB * 0.8), blanketW);
        for (int dx = startX; dx < GAME_WIDTH; dx += blanketW) {
            g2d.drawImage(fogGroundBlanket, dx, blanketY, blanketW, blanketH, null);
        }

        g2d.dispose();
    }

    /**
     * Renders the mid-ground drifting mist sheet and low ground blanket in front of terrain and decorations.
     *
     * @param g            The graphics context.
     * @param xLevelOffset Horizontal camera offset in world pixels.
     * @param yLevelOffset Vertical camera offset in world pixels.
     * @param fogDensity   Normalized foreground fog density.
     */
    public void renderForeground(Graphics g, int xLevelOffset, int yLevelOffset, float fogDensity) {
        if (fogDensity <= 0.01f) return;

        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

        float breath = (float) (0.92 + 0.08 * Math.sin(fogPulsePhase));
        float strength = Math.min(1.65f, fogDensity * breath);

        int tileW2 = (int) (440 * SCALE);
        int tileH2 = (int) (240 * SCALE);
        double bobY = Math.sin(fogPulsePhase * 1.3) * (10 * SCALE);
        drawTiledFogSheet(g2d, fogSheetB, xLevelOffset * 0.72 + fogScrollB, yLevelOffset * 0.65 + bobY, tileW2, tileH2, Math.min(0.80f, 0.44f * strength));

        int blanketW = (int) (400 * SCALE);
        int blanketH = (int) (GAME_HEIGHT * 0.72);
        int blanketY = GAME_HEIGHT - blanketH + (int) (Math.cos(fogPulsePhase) * 6 * SCALE);
        float blanketAlpha = Math.min(0.86f, 0.50f * strength);
        g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, blanketAlpha));
        int startX = -Math.floorMod((int) Math.round(xLevelOffset * 0.96 + fogScrollC), blanketW);
        for (int dx = startX; dx < GAME_WIDTH; dx += blanketW) {
            g2d.drawImage(fogGroundBlanket, dx, blanketY, blanketW, blanketH, null);
        }

        g2d.dispose();
    }

    private void drawTiledFogSheet(Graphics2D g2d, BufferedImage tex, double offsetX, double offsetY, int tileW, int tileH, float alpha) {
        if (alpha <= 0.01f) return;
        g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
        int startX = -Math.floorMod((int) Math.round(offsetX), tileW);
        int startY = -Math.floorMod((int) Math.round(offsetY), tileH);
        for (int y = startY; y < GAME_HEIGHT; y += tileH) {
            for (int x = startX; x < GAME_WIDTH; x += tileW) {
                g2d.drawImage(tex, x, y, tileW, tileH, null);
            }
        }
    }

    /**
     * Bakes a horizontally seamless, vertically tileable 2D domain-warped FBM fog texture once at startup.
     */
    private BufferedImage bakeDomainWarpedFogSheet(int w, int h, int seed, boolean bottomWeighted, Color shadowCol, Color highlightCol) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            double ny = (double) y / h;
            double vWeight = bottomWeighted ? Math.pow(ny, 0.85) * Math.sin(Math.min(1.0, (1.0 - ny) * 4.5) * (Math.PI * 0.5)) : 1.0;

            for (int x = 0; x < w; x++) {
                double nx = (double) x / w;

                double qx = periodicFbm(nx, ny, 3, 2, 3, seed);
                double qy = periodicFbm(nx + 0.37, ny + 0.61, 3, 2, 3, seed + 101);
                double f = periodicFbm(nx + 0.28 * qx, ny + 0.28 * qy, 4, 3, 4, seed + 257);

                double contrast = Math.max(0.0, Math.min(1.0, (f - 0.22) / 0.56));
                double smoothDensity = contrast * contrast * (3.0 - 2.0 * contrast) * vWeight;
                int alpha = (int) Math.round(smoothDensity * 235);
                if (alpha <= 2) continue;

                int r = (int) (shadowCol.getRed() + (highlightCol.getRed() - shadowCol.getRed()) * contrast);
                int g = (int) (shadowCol.getGreen() + (highlightCol.getGreen() - shadowCol.getGreen()) * contrast);
                int b = (int) (shadowCol.getBlue() + (highlightCol.getBlue() - shadowCol.getBlue()) * contrast);
                img.setRGB(x, y, (Math.min(255, alpha) << 24) | (r << 16) | (g << 8) | b);
            }
        }
        return ImageUtils.toCompatibleImage(img);
    }

    private double periodicFbm(double nx, double ny, int baseFreqX, int baseFreqY, int octaves, int seed) {
        double sum = 0.0;
        double amp = 0.5;
        double norm = 0.0;
        int fx = baseFreqX;
        int fy = baseFreqY;
        for (int o = 0; o < octaves; o++) {
            sum += amp * periodicValueNoise(nx * fx, ny * fy, fx, fy, seed + o * 31);
            norm += amp;
            amp *= 0.5;
            fx *= 2;
            fy *= 2;
        }
        return sum / norm;
    }

    private double periodicValueNoise(double x, double y, int periodX, int periodY, int seed) {
        int x0 = (int) Math.floor(x);
        int y0 = (int) Math.floor(y);
        double tx = x - x0;
        double ty = y - y0;
        double u = tx * tx * (3.0 - 2.0 * tx);
        double v = ty * ty * (3.0 - 2.0 * ty);

        int ix0 = Math.floorMod(x0, periodX);
        int ix1 = Math.floorMod(x0 + 1, periodX);
        int iy0 = Math.floorMod(y0, periodY);
        int iy1 = Math.floorMod(y0 + 1, periodY);

        double n00 = latticeHash(ix0, iy0, seed);
        double n10 = latticeHash(ix1, iy0, seed);
        double n01 = latticeHash(ix0, iy1, seed);
        double n11 = latticeHash(ix1, iy1, seed);

        double nx0 = n00 + u * (n10 - n00);
        double nx1 = n01 + u * (n11 - n01);
        return nx0 + v * (nx1 - nx0);
    }

    private double latticeHash(int x, int y, int seed) {
        int h = x * 374761393 + y * 668265263 + seed * 1442695041;
        h = (h ^ (h >> 13)) * 1274126177;
        return ((h ^ (h >> 16)) & 0x7FFFFFFF) / (double) 0x7FFFFFFF;
    }
}