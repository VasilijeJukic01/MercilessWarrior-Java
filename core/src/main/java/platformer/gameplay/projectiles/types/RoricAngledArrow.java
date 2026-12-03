package platformer.gameplay.projectiles.types;

import platformer.engine.animation.SpriteManager;
import platformer.platform.debug.DebugSettings;
import platformer.gameplay.entities.Direction;
import platformer.gameplay.entities.player.Player;
import platformer.world.gameObjects.ObjectManager;
import platformer.gameplay.projectiles.PRType;
import platformer.gameplay.projectiles.Projectile;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

import static platformer.engine.physics.CollisionDetector.isSolid;
import static platformer.shared.constants.Constants.*;

/**
 * Sub-pixel angled aerial arrow fired by Roric during jumps, Gale Fan Volleys, and Sniper shots.
 */
public class RoricAngledArrow extends Projectile {

    private static final int TRAIL_COUNT = 8;
    private static final double AERIAL_SPEED_BOOST = 1.32;

    private final BufferedImage image;
    private final Direction creatorDirection;
    private final boolean spawnsTrapOnImpact;
    private final boolean sniperShot;

    private double centerX, centerY;
    private final double vx, vy;
    private final double currentAngle;

    private final double[] trailX = new double[TRAIL_COUNT];
    private final double[] trailY = new double[TRAIL_COUNT];
    private int trailCount = 0;
    private int trailHead = 0;

    public RoricAngledArrow(int xPos, int yPos, double angle, boolean spawnsTrap, Direction creatorDirection) {
        this(xPos, yPos, angle, spawnsTrap, creatorDirection, 1.0);
    }

    public RoricAngledArrow(int xPos, int yPos, double angle, boolean spawnsTrap, Direction creatorDirection, double speedMultiplier) {
        super(PRType.RORIC_ANGLED_ARROW, creatorDirection);
        this.image = SpriteManager.getInstance().getRoricArrowImage();
        this.spawnsTrapOnImpact = spawnsTrap;
        this.creatorDirection = creatorDirection;
        this.sniperShot = speedMultiplier > 1.2;
        this.centerX = xPos;
        this.centerY = yPos;
        this.currentAngle = angle;
        double spd = ANGLED_ARROW_SPEED * (sniperShot ? speedMultiplier : AERIAL_SPEED_BOOST * speedMultiplier);
        this.vx = Math.cos(angle) * spd;
        this.vy = Math.sin(angle) * spd;
        double hbSize = 10.0 * SCALE;
        super.hitBox = new Rectangle2D.Double(centerX - hbSize * 0.5, centerY - hbSize * 0.5, hbSize, hbSize);
    }

    @Override
    public void update(Player player, ObjectManager objectManager, int[][] levelData) {
        if (!alive) return;

        trailX[trailHead] = centerX;
        trailY[trailHead] = centerY;
        trailHead = (trailHead + 1) % TRAIL_COUNT;
        if (trailCount < TRAIL_COUNT) trailCount++;

        centerX += vx;
        centerY += vy;

        hitBox.x = centerX - hitBox.width * 0.5;
        hitBox.y = centerY - hitBox.height * 0.5;

        double tipX = centerX + Math.cos(currentAngle) * (ARROW_WID * 0.45);
        double tipY = centerY + Math.sin(currentAngle) * (ARROW_WID * 0.45);
        if (levelData != null && isSolid(tipX, tipY, levelData)) {
            this.alive = false;
            if (spawnsTrapOnImpact && tipY > TILES_SIZE * 2) {
                objectManager.spawnRoricTrap((int) centerX, (int) tipY, creatorDirection);
            }
        }
    }

    @Override
    public boolean isDeflectableByArenaShield() {
        return true;
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        Color trailCol = sniperShot ? new Color(175, 255, 120) : (spawnsTrapOnImpact ? new Color(210, 255, 95) : new Color(85, 255, 165));
        double maxThick = (sniperShot ? 4.0 : 3.0) * SCALE;

        for (int i = 0; i < trailCount - 1; i++) {
            int idxA = (trailHead - 1 - i + TRAIL_COUNT) % TRAIL_COUNT;
            int idxB = (trailHead - 2 - i + TRAIL_COUNT) % TRAIL_COUNT;
            float ratio = 1.0f - ((float) i / TRAIL_COUNT);
            g2d.setStroke(new BasicStroke((float) Math.max(1.2, maxThick * ratio), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2d.setColor(new Color(trailCol.getRed(), trailCol.getGreen(), trailCol.getBlue(), (int) (ratio * 185)));
            g2d.drawLine((int) (trailX[idxA] - xLevelOffset), (int) (trailY[idxA] - yLevelOffset), (int) (trailX[idxB] - xLevelOffset), (int) (trailY[idxB] - yLevelOffset));
        }

        double sx = centerX - xLevelOffset, sy = centerY - yLevelOffset;
        AffineTransform oldTx = g2d.getTransform();
        g2d.translate(sx, sy);
        g2d.rotate(currentAngle);
        g2d.drawImage(image, -ARROW_WID / 2, -ARROW_HEI / 2, ARROW_WID, ARROW_HEI, null);

        int tipR = Math.max(2, scale(sniperShot ? 4.8 : 3.4));
        g2d.setColor(new Color(trailCol.getRed(), trailCol.getGreen(), trailCol.getBlue(), 195));
        g2d.fillOval(ARROW_WID / 2 - tipR, -tipR, tipR * 2, tipR * 2);
        g2d.setColor(new Color(245, 255, 235, 240));
        int coreR = Math.max(1, scale(2.0));
        g2d.fillOval(ARROW_WID / 2 - coreR, -coreR, coreR * 2, coreR * 2);
        g2d.setTransform(oldTx);

        g2d.dispose();
        if (DebugSettings.getInstance().isDebugMode()) {
            renderHitBox(g, xLevelOffset, yLevelOffset, Color.CYAN);
        }
    }

    @Override
    public Shape getShapeBounds() {
        return hitBox;
    }
}