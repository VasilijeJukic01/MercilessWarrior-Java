package platformer.gameplay.entities.enemies.renderer;

import platformer.gameplay.entities.enemies.Enemy;
import platformer.gameplay.entities.enemies.loader.EnemyDefinition;
import platformer.shared.utils.ImageUtils;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

import static platformer.shared.constants.Constants.SCALE;

/**
 * Strategy interface for rendering different types of enemies in the game.
 *
 * @param <T> The specific type of enemy to render.
 */
public interface EnemyRenderer<T extends Enemy> {

    Color PARRY_RIM_COLOR = new Color(255, 65, 50, 245);
    Color PARRY_FLASH_COLOR = new Color(255, 225, 130, 255);
    Color HIT_FLASH_COLOR = new Color(255, 255, 255, 255);

    Map<BufferedImage, BufferedImage> PARRY_RIM_CACHE = Collections.synchronizedMap(new WeakHashMap<>());
    Map<BufferedImage, BufferedImage> PARRY_FLASH_CACHE = Collections.synchronizedMap(new WeakHashMap<>());
    Map<BufferedImage, BufferedImage> HIT_FLASH_CACHE = Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Renders an enemy of type T on the screen.
     *
     * @param g The graphics object to draw on.
     * @param enemy The enemy of type T to render.
     * @param xLevelOffset The x offset for rendering.
     * @param yLevelOffset The y offset for rendering.
     */
    void render(Graphics g, T enemy, int xLevelOffset, int yLevelOffset);

    /**
     * Renders a standard enemy using the draw dimensions and offsets defined in its {@link EnemyDefinition}.
     */
    default void renderStandard(Graphics g, T enemy, BufferedImage[][] animations, int xLevelOffset, int yLevelOffset, Color hitboxColor) {
        EnemyDefinition def = enemy.getDefinition();
        int fS = enemy.getFlipSign();
        int x = (fS == 1) ? ((int) enemy.getHitBox().x - def.getXOffset() - xLevelOffset) : ((int) (enemy.getHitBox().x + enemy.getHitBox().width) + def.getXOffset() - xLevelOffset);
        int y = (int) enemy.getHitBox().y - def.getYOffset() - yLevelOffset + (int) enemy.getPushOffset() + 1;
        drawEnemySprite(g, enemy, animations[enemy.getEnemyAction().ordinal()][enemy.getAnimIndex()], x, y, def.getDrawWidth() * fS, def.getDrawHeight());
        enemy.hitBoxRenderer(g, xLevelOffset, yLevelOffset, hitboxColor);
        enemy.attackBoxRenderer(g, xLevelOffset, yLevelOffset);
    }

    /**
     * Draws the enemy sprite with hit-stop micro-jitter, cached white impact flashes, and a crisp parry windup rim + weapon glint star.
     */
    default void drawEnemySprite(Graphics g, T enemy, BufferedImage frame, int x, int y, int width, int height) {
        if (frame == null) return;
        int drawX = x + enemy.getHitJitterOffsetX();
        float hitFlashAlpha = enemy.getHitFlashAlpha();

        if (enemy.isParryWindup()) {
            BufferedImage rimSilhouette = PARRY_RIM_CACHE.computeIfAbsent(frame, f -> bakeSilhouette(f, PARRY_RIM_COLOR));
            BufferedImage flashSilhouette = PARRY_FLASH_CACHE.computeIfAbsent(frame, f -> bakeSilhouette(f, PARRY_FLASH_COLOR));

            int rimStep = Math.max(1, (int) Math.round(SCALE * 1.25));
            g.drawImage(rimSilhouette, drawX - rimStep, y, width, height, null);
            g.drawImage(rimSilhouette, drawX + rimStep, y, width, height, null);
            g.drawImage(rimSilhouette, drawX, y - rimStep, width, height, null);
            g.drawImage(rimSilhouette, drawX, y + rimStep, width, height, null);

            g.drawImage(frame, drawX, y, width, height, null);

            double progress = (double) enemy.getAnimTick() / Math.max(1, enemy.getAnimSpeed());
            float pulse = (float) Math.cos(Math.min(1.0, progress) * Math.PI * 0.5);
            float tintAlpha = Math.max(0.08f, Math.min(0.28f, (30.0f + 42.0f * pulse) / 255.0f));

            Graphics2D g2d = (Graphics2D) g.create();
            g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, tintAlpha));
            g2d.drawImage(flashSilhouette, drawX, y, width, height, null);
            g2d.dispose();

            renderParryWeaponGlint(g, drawX + width * 0.62, y + height * 0.44, pulse);
        }
        else {
            g.drawImage(frame, drawX, y, width, height, null);
        }

        if (hitFlashAlpha > 0.02f) {
            BufferedImage whiteSilhouette = HIT_FLASH_CACHE.computeIfAbsent(frame, f -> bakeSilhouette(f, HIT_FLASH_COLOR));
            Graphics2D g2d = (Graphics2D) g.create();
            g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, hitFlashAlpha));
            g2d.drawImage(whiteSilhouette, drawX, y, width, height, null);
            g2d.dispose();
        }
    }

    private static void renderParryWeaponGlint(Graphics g, double cx, double cy, float pulse) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        double outerArm = (10.5 + 8.5 * pulse) * SCALE;
        double innerCore = (1.8 + 1.0 * pulse) * SCALE;
        int alpha = Math.max(0, Math.min(255, (int) (175 + 80 * pulse)));

        AffineTransform old = g2d.getTransform();
        g2d.translate(cx, cy);
        g2d.rotate(Math.toRadians(12.0 + (1.0 - pulse) * 20.0));

        Path2D.Double outerStar = buildFourPointStar(outerArm, innerCore * 1.35);
        g2d.setColor(new Color(255, 75, 50, (int) (alpha * 0.85)));
        g2d.fill(outerStar);

        Path2D.Double midStar = buildFourPointStar(outerArm * 0.78, innerCore * 0.9);
        g2d.setColor(new Color(255, 220, 95, alpha));
        g2d.fill(midStar);

        Path2D.Double coreStar = buildFourPointStar(outerArm * 0.48, innerCore * 0.55);
        g2d.setColor(new Color(255, 255, 245, alpha));
        g2d.fill(coreStar);

        g2d.setTransform(old);
        g2d.dispose();
    }

    private static Path2D.Double buildFourPointStar(double outerR, double innerR) {
        Path2D.Double star = new Path2D.Double();
        for (int i = 0; i < 8; i++) {
            double a = i * (Math.PI / 4.0);
            double r = (i % 2 == 0) ? outerR : innerR;
            double px = Math.cos(a) * r;
            double py = Math.sin(a) * r;
            if (i == 0) star.moveTo(px, py);
            else star.lineTo(px, py);
        }
        star.closePath();
        return star;
    }

    private static BufferedImage bakeSilhouette(BufferedImage src, Color tint) {
        BufferedImage out = ImageUtils.createCompatibleImage(src.getWidth(), src.getHeight());
        Graphics2D g2d = out.createGraphics();
        g2d.drawImage(src, 0, 0, null);
        g2d.setComposite(AlphaComposite.SrcAtop);
        g2d.setColor(tint);
        g2d.fillRect(0, 0, src.getWidth(), src.getHeight());
        g2d.dispose();
        return out;
    }

    /**
     * Renders golden 4-point stars and comet-tail arcs orbiting along two intersecting, tilted 3D ellipses above a stunned enemy's head.
     */
    default void renderStunStars(Graphics g, T enemy, int xLevelOffset, int yLevelOffset) {
        if (!enemy.isStunned()) return;

        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        double time = System.currentTimeMillis() * 0.0115;
        double centerX = enemy.getHitBox().getCenterX() - xLevelOffset;
        double centerY = enemy.getHitBox().y - yLevelOffset - (11 * SCALE) + Math.sin(time * 0.6) * (1.5 * SCALE);

        double rx = 14.5 * SCALE;
        double ry = 4.8 * SCALE;
        double[] planeTilts = {Math.toRadians(17) + Math.sin(time * 0.35) * 0.12, Math.toRadians(-17) + Math.cos(time * 0.35) * 0.12};
        for (int rIdx = 0; rIdx < planeTilts.length; rIdx++) {
            AffineTransform old = g2d.getTransform();
            g2d.translate(centerX, centerY);
            g2d.rotate(planeTilts[rIdx]);
            g2d.setColor(rIdx == 0 ? new Color(255, 215, 65, 70) : new Color(255, 180, 40, 50));
            g2d.setStroke(new BasicStroke(1.0f * SCALE));
            double rScale = (rIdx == 0) ? 1.0 : 0.86;
            g2d.drawOval((int) (-rx * rScale), (int) (-ry * rScale), (int) (rx * 2 * rScale), (int) (ry * 2 * rScale));
            g2d.setTransform(old);
        }

        int starCount = 4;
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < starCount; i++) {
                int ringIdx = i % 2;
                double dir = (ringIdx == 0) ? 1.0 : -1.0;
                double rScale = (ringIdx == 0) ? 1.0 : 0.86;
                double angle = (time * dir * (ringIdx == 0 ? 1.0 : 1.18)) + (i * (Math.PI * 2.0 / starCount));
                double depth = Math.sin(angle);
                boolean isFront = depth >= 0;
                if ((pass == 0 && isFront) || (pass == 1 && !isFront)) continue;

                double tilt = planeTilts[ringIdx];
                double cosT = Math.cos(tilt);
                double sinT = Math.sin(tilt);

                for (int t = 3; t >= 1; t--) {
                    double trailAngle = angle - dir * (t * 0.18);
                    double txLocal = Math.cos(trailAngle) * rx * rScale;
                    double tyLocal = Math.sin(trailAngle) * ry * rScale;
                    int tx = (int) Math.round(centerX + txLocal * cosT - tyLocal * sinT);
                    int ty = (int) Math.round(centerY + txLocal * sinT + tyLocal * cosT);
                    int dotS = Math.max(2, (int) ((3.2 - t * 0.6) * SCALE));
                    int dotA = (4 - t) * (isFront ? 38 : 22);
                    g2d.setColor(new Color(255, 210, 50, dotA));
                    g2d.fillOval(tx - dotS / 2, ty - dotS / 2, dotS, dotS);
                }

                double lx = Math.cos(angle) * rx * rScale;
                double ly = depth * ry * rScale;
                double sx = centerX + lx * cosT - ly * sinT;
                double sy = centerY + lx * sinT + ly * cosT;

                double depthScale = 0.70 + 0.38 * ((depth + 1.0) * 0.5);
                double outerR = 4.2 * SCALE * depthScale;
                double innerR = 1.6 * SCALE * depthScale;

                Path2D.Double star = new Path2D.Double();
                for (int p = 0; p < 8; p++) {
                    double a = (p * Math.PI / 4.0) + (time * 0.85 * dir);
                    double r = (p % 2 == 0) ? outerR : innerR;
                    double px = sx + Math.cos(a) * r;
                    double py = sy + Math.sin(a) * r;
                    if (p == 0) star.moveTo(px, py);
                    else star.lineTo(px, py);
                }
                star.closePath();

                int alpha = isFront ? 245 : 150;
                g2d.setColor(ringIdx == 0 ? new Color(255, 205, 35, alpha) : new Color(255, 175, 25, alpha));
                g2d.fill(star);

                if (isFront) {
                    int coreR = Math.max(1, (int) (1.5 * SCALE));
                    g2d.setColor(new Color(255, 252, 220, 240));
                    g2d.fillOval((int) sx - coreR, (int) sy - coreR, coreR * 2, coreR * 2);
                }
            }
        }

        g2d.dispose();
    }
}