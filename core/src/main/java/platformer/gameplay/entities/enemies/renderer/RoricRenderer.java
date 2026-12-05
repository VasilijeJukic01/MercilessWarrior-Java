package platformer.gameplay.entities.enemies.renderer;

import platformer.engine.animation.SpriteManager;
import platformer.gameplay.entities.Direction;
import platformer.gameplay.entities.enemies.EnemyType;
import platformer.gameplay.entities.enemies.boss.Roric;
import platformer.gameplay.entities.enemies.boss.roric.RoricClone;
import platformer.gameplay.entities.enemies.boss.roric.RoricState;

import java.awt.*;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;

import static platformer.shared.constants.Constants.*;

public class RoricRenderer implements EnemyRenderer<Roric> {

    private static final int SATELLITE_COUNT = 4;
    private final BufferedImage[][] animations;
    private double orbitPhase = 0.0;

    public RoricRenderer() {
        this.animations = SpriteManager.getInstance().getEnemyAnimations(EnemyType.RORIC);
    }

    @Override
    public void render(Graphics g, Roric roric, int xLevelOffset, int yLevelOffset) {
        if (!roric.isVisible()) return;

        int fC = roric.getFlipCoefficient(), fS = roric.getFlipSign();
        int worldX = (int) roric.getHitBox().x - RORIC_X_OFFSET + fC;
        int worldY = (int) roric.getHitBox().y - RORIC_Y_OFFSET + (int) roric.getPushOffset() + 1;
        if (roric.getDirection() == Direction.RIGHT) worldX -= (int) (25 * SCALE);
        else if (fS == -1) worldX -= (int) (21 * SCALE);

        RoricState st = roric.getState();
        boolean isClone = (roric instanceof RoricClone);
        boolean showTrail = !isClone && (st == RoricState.JUMPING || st == RoricState.REPOSITIONING || st == RoricState.AERIAL_ATTACK || st == RoricState.ARROW_STRIKE);
        AfterimageTrail trail = roric.getAfterimageTrail();
        if (showTrail) {
            trail.record(worldX, worldY, fS, roric.getEnemyAction().ordinal(), roric.getAnimIndex());
            trail.render(g, animations, RORIC_WIDTH, RORIC_HEIGHT, xLevelOffset, yLevelOffset, 0.36f);
        }
        else {
            trail.clear();
        }

        int centerX = (int) (roric.getHitBox().getCenterX() - xLevelOffset);
        int centerY = (int) (roric.getHitBox().getCenterY() - yLevelOffset);
        boolean isCelestial = !isClone && st == RoricState.CELESTIAL_RAIN;

        if (isClone) {
            renderCloneAura(g, centerX, centerY);
        }
        if (isCelestial) {
            orbitPhase += 0.055;
            renderBackStormVortex(g, centerX, centerY);
            renderOrbitingSpirits(g, centerX, centerY, false);
        }

        if (roric.isSniperTelegraphActive()) {
            renderSniperSightline(g, roric, centerX, centerY);
        }

        int x = worldX - xLevelOffset;
        int y = worldY - yLevelOffset;
        BufferedImage frame = animations[roric.getEnemyAction().ordinal()][roric.getAnimIndex()];

        if (isClone) {
            Graphics2D gClone = (Graphics2D) g.create();
            gClone.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.78f));
            drawEnemySprite(gClone, roric, frame, x, y, RORIC_WIDTH * fS, RORIC_HEIGHT);
            gClone.dispose();
        }
        else drawEnemySprite(g, roric, frame, x, y, RORIC_WIDTH * fS, RORIC_HEIGHT);

        if (isCelestial) renderOrbitingSpirits(g, centerX, centerY, true);

        roric.hitBoxRenderer(g, xLevelOffset, yLevelOffset, Color.BLUE);
        roric.attackBoxRenderer(g, xLevelOffset, yLevelOffset);
    }

    private void renderSniperSightline(Graphics g, Roric roric, int cx, int cy) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        float prog = Math.max(0.0f, Math.min(1.0f, roric.getSniperTelegraphProgress()));
        double angle = roric.getSniperAimAngle();
        double len = GAME_WIDTH * 1.25;
        double startX = cx + Math.cos(angle) * (16 * SCALE);
        double startY = cy - (2 * SCALE) + Math.sin(angle) * (16 * SCALE);
        double endX = startX + Math.cos(angle) * len;
        double endY = startY + Math.sin(angle) * len;

        int glowAlpha = (int) (75 + 150 * prog);
        g2d.setColor(new Color(110, 255, 165, glowAlpha));
        g2d.setStroke(new BasicStroke((3.2f - prog * 1.6f) * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2d.drawLine((int) startX, (int) startY, (int) endX, (int) endY);

        g2d.setColor(new Color(245, 255, 225, Math.min(255, glowAlpha + 55)));
        g2d.setStroke(new BasicStroke(1.1f * SCALE));
        g2d.drawLine((int) startX, (int) startY, (int) endX, (int) endY);

        int glintR = Math.max(3, (int) ((5.0 + 7.0 * prog) * SCALE));
        RadialGradientPaint muzzle = new RadialGradientPaint(
                new Point2D.Double(startX, startY), glintR,
                new float[]{0.0f, 0.5f, 1.0f},
                new Color[]{new Color(255, 255, 235, 240), new Color(110, 255, 165, 175), new Color(20, 160, 80, 0)}
        );
        g2d.setPaint(muzzle);
        g2d.fillOval((int) (startX - glintR), (int) (startY - glintR), glintR * 2, glintR * 2);

        g2d.dispose();
    }

    private void renderCloneAura(Graphics g, int cx, int cy) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int r = scale(26);
        RadialGradientPaint aura = new RadialGradientPaint(
                new Point2D.Float(cx, cy), r,
                new float[]{0.0f, 0.55f, 1.0f},
                new Color[]{new Color(115, 255, 175, 115), new Color(35, 195, 115, 55), new Color(10, 80, 50, 0)}
        );
        g2d.setPaint(aura);
        g2d.fillOval(cx - r, cy - r, r * 2, r * 2);
        g2d.dispose();
    }

    private void renderBackStormVortex(Graphics g, int cx, int cy) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        double pulse = (1.0 + Math.sin(orbitPhase * 1.4)) / 2.0;
        int glowR = (int) ((36 + pulse * 8) * SCALE);
        RadialGradientPaint backGlow = new RadialGradientPaint(
                new Point2D.Float(cx, cy), glowR,
                new float[]{0.0f, 0.55f, 1.0f},
                new Color[]{new Color(195, 255, 210, 95), new Color(45, 225, 135, 50), new Color(10, 110, 60, 0)}
        );
        g2d.setPaint(backGlow);
        g2d.fillOval(cx - glowR, cy - glowR, glowR * 2, glowR * 2);

        g2d.setStroke(new BasicStroke(1.5f * SCALE));
        int ringR = (int) ((28 + pulse * 4) * SCALE);
        g2d.setColor(new Color(145, 255, 185, 120));
        g2d.drawOval(cx - ringR, cy - ringR, ringR * 2, ringR * 2);

        g2d.dispose();
    }

    private void renderOrbitingSpirits(Graphics g, int cx, int cy, boolean frontPass) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        double rx = 38 * SCALE;
        double ry = 12 * SCALE;

        for (int i = 0; i < SATELLITE_COUNT; i++) {
            double angle = orbitPhase * 1.3 + (i * Math.PI / 2.0);
            double z = Math.sin(angle);
            boolean isFront = (z >= 0);
            if (isFront != frontPass) continue;

            double planeTilt = (i % 2 == 0) ? Math.toRadians(28) : Math.toRadians(-28);
            double localX = Math.cos(angle) * rx;
            double localY = Math.sin(angle) * ry;
            boolean goldOrb = (i % 2 == 1);

            for (int t = 3; t >= 1; t--) {
                double trailAngle = angle - (t * 0.14);
                double txLocal = Math.cos(trailAngle) * rx;
                double tyLocal = Math.sin(trailAngle) * ry;
                int tx = cx + (int) (txLocal * Math.cos(planeTilt) - tyLocal * Math.sin(planeTilt));
                int ty = cy + (int) (txLocal * Math.sin(planeTilt) + tyLocal * Math.cos(planeTilt));
                int tSize = (int) ((6 - t) * SCALE);
                int tAlpha = (4 - t) * 28;
                g2d.setColor(goldOrb ? new Color(255, 215, 70, tAlpha) : new Color(80, 255, 165, tAlpha));
                g2d.fillOval(tx - tSize / 2, ty - tSize / 2, tSize, tSize);
            }

            int ox = cx + (int) (localX * Math.cos(planeTilt) - localY * Math.sin(planeTilt));
            int oy = cy + (int) (localX * Math.sin(planeTilt) + localY * Math.cos(planeTilt));

            double depthScale = 0.85 + 0.30 * ((z + 1.0) / 2.0);
            int haloR = Math.max(3, (int) (8.5 * SCALE * depthScale));
            int coreR = Math.max(2, (int) (3.2 * SCALE * depthScale));
            Color midCol = goldOrb ? new Color(255, 210, 60, 175) : new Color(65, 255, 155, 175);
            Color edgeCol = goldOrb ? new Color(200, 130, 0, 0) : new Color(15, 140, 75, 0);

            RadialGradientPaint satGlow = new RadialGradientPaint(
                    new Point2D.Float(ox, oy), haloR,
                    new float[]{0.0f, 0.5f, 1.0f},
                    new Color[]{new Color(245, 255, 230, 240), midCol, edgeCol}
            );
            g2d.setPaint(satGlow);
            g2d.fillOval(ox - haloR, oy - haloR, haloR * 2, haloR * 2);
            g2d.setColor(Color.WHITE);
            g2d.fillOval(ox - coreR, oy - coreR, coreR * 2, coreR * 2);
        }

        g2d.dispose();
    }
}