package platformer.model.projectiles.types;

import platformer.animation.SpriteManager;
import platformer.audio.Audio;
import platformer.model.entities.Direction;
import platformer.model.entities.player.Player;
import platformer.model.gameObjects.ObjectManager;
import platformer.model.projectiles.PRType;
import platformer.model.projectiles.Projectile;
import platformer.physics.CollisionDetector;

import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

import static platformer.constants.Constants.*;

/**
 * High-visibility spirit arrow fired by Roric.
 */
public class RoricArrow extends Projectile {

    public enum Mode {
        STANDARD,
        SNIPER,
        RICOCHET
    }

    private static final int TRAIL_COUNT = 8;

    private final BufferedImage image;
    private final Mode mode;
    private final double speed;
    private Direction travelDirection;
    private int bouncesRemaining;

    private final double[] trailX = new double[TRAIL_COUNT];
    private final double[] trailY = new double[TRAIL_COUNT];
    private int trailCount = 0;
    private int trailHead = 0;
    private int bounceFlashTick = 0;
    private double bounceWorldX = 0;
    private double bounceWorldY = 0;

    public RoricArrow(int xPos, int yPos, Direction direction, double speedMultiplier, Mode mode) {
        super(PRType.RORIC_ARROW, direction);
        this.image = SpriteManager.getInstance().getRoricArrowImage();
        this.mode = mode;
        this.travelDirection = direction;
        this.bouncesRemaining = (mode == Mode.RICOCHET) ? 1 : 0;
        double modeMult = (mode == Mode.SNIPER) ? 1.25 : 1.0;
        this.speed = RORIC_ARROW_SPEED * speedMultiplier * modeMult;
        initHitBox(xPos, yPos);
    }

    private void initHitBox(int xPos, int yPos) {
        int xOffset = (direction == Direction.RIGHT) ? RORIC_ARROW_OFFSET_X_RIGHT : RORIC_ARROW_OFFSET_X_LEFT;
        super.hitBox = new Rectangle2D.Double(xPos + xOffset, yPos + RORIC_ARROW_OFFSET_Y, ARROW_WID, ARROW_HEI);
    }

    @Override
    public void updatePosition(Player player) {
        if (bounceFlashTick > 0) bounceFlashTick--;
        recordTrail();
        double xDir = (travelDirection == Direction.LEFT) ? -1.0 : 1.0;
        hitBox.x += xDir * speed;
    }

    @Override
    public void updatePosition(Player player, ObjectManager objectManager, int[][] levelData) {
        if (!alive || bouncesRemaining <= 0 || levelData == null) return;

        double dirSign = (travelDirection == Direction.LEFT) ? -1.0 : 1.0;
        double levelPixelW = levelData.length * TILES_SIZE;
        double leftBoundary = TILES_SIZE * 1.2;
        double rightBoundary = levelPixelW - (TILES_SIZE * 1.2);
        double lookAheadX = (dirSign > 0) ? (hitBox.getMaxX() + speed) : (hitBox.x - speed);

        boolean hitBarrier = (dirSign < 0 && lookAheadX <= leftBoundary) || (dirSign > 0 && lookAheadX >= rightBoundary) || CollisionDetector.isSolid(lookAheadX, hitBox.getCenterY(), levelData);

        if (hitBarrier) {
            bouncesRemaining--;
            bounceWorldX = (dirSign < 0) ? leftBoundary : rightBoundary;
            bounceWorldY = hitBox.getCenterY();
            travelDirection = (travelDirection == Direction.LEFT) ? Direction.RIGHT : Direction.LEFT;
            hitBox.x = (dirSign < 0) ? (leftBoundary + 4 * SCALE) : (rightBoundary - hitBox.width - 4 * SCALE);
            double liftedY = hitBox.y - (18 * SCALE);
            if (!CollisionDetector.isSolid(hitBox.getCenterX(), liftedY, levelData)) {
                hitBox.y = liftedY;
            }
            bounceFlashTick = 22;
            trailCount = 0;
            Audio.getInstance().getAudioPlayer().playBlockSound("Enemy");
        }
    }

    private void recordTrail() {
        trailX[trailHead] = hitBox.getCenterX();
        trailY[trailHead] = hitBox.getCenterY();
        trailHead = (trailHead + 1) % TRAIL_COUNT;
        if (trailCount < TRAIL_COUNT) trailCount++;
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        renderCometTrail(g2d, xLevelOffset, yLevelOffset);

        int flipSign = (travelDirection == Direction.LEFT) ? -1 : 1;
        int flipWidth = (travelDirection == Direction.LEFT) ? ARROW_WID : 0;
        int x = (int) hitBox.x - xLevelOffset + flipWidth;
        int y = (int) hitBox.y - yLevelOffset;

        g2d.drawImage(image, x, y, ARROW_WID * flipSign, ARROW_HEI, null);

        int tipX = (int) ((travelDirection == Direction.LEFT ? hitBox.x : hitBox.getMaxX()) - xLevelOffset);
        int tipY = (int) (hitBox.getCenterY() - yLevelOffset);
        Color tipColor = getAccentColor();
        int glowR = scale(mode == Mode.SNIPER ? 6.5 : 4.5);
        g2d.setColor(new Color(tipColor.getRed(), tipColor.getGreen(), tipColor.getBlue(), 165));
        g2d.fillOval(tipX - glowR, tipY - glowR, glowR * 2, glowR * 2);
        g2d.setColor(new Color(245, 255, 235, 235));
        int coreR = Math.max(2, scale(2.0));
        g2d.fillOval(tipX - coreR, tipY - coreR, coreR * 2, coreR * 2);

        if (bounceFlashTick > 0) {
            float life = bounceFlashTick / 22.0f;
            int bx = (int) (bounceWorldX - xLevelOffset);
            int by = (int) (bounceWorldY - yLevelOffset);
            int halfH = (int) ((16.0 + (1.0 - life) * 24.0) * SCALE);
            g2d.setColor(new Color(90, 255, 235, (int) (life * 220)));
            g2d.setStroke(new BasicStroke(3.2f * SCALE * life, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2d.drawLine(bx, by - halfH, bx, by + halfH);
            g2d.setColor(new Color(245, 255, 255, (int) (life * 240)));
            g2d.setStroke(new BasicStroke(1.2f * SCALE));
            g2d.drawLine(bx, by - halfH / 2, bx, by + halfH / 2);
        }

        g2d.dispose();
        renderHitBox(g, xLevelOffset, yLevelOffset, Color.MAGENTA);
    }

    private void renderCometTrail(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        if (trailCount < 2) return;
        Color accent = getAccentColor();
        double maxThick = (mode == Mode.SNIPER ? 4.2 : 2.8) * SCALE;

        for (int i = 0; i < trailCount - 1; i++) {
            int idxA = (trailHead - 1 - i + TRAIL_COUNT) % TRAIL_COUNT;
            int idxB = (trailHead - 2 - i + TRAIL_COUNT) % TRAIL_COUNT;
            float ratio = 1.0f - ((float) i / TRAIL_COUNT);

            int x1 = (int) (trailX[idxA] - xLevelOffset);
            int y1 = (int) (trailY[idxA] - yLevelOffset);
            int x2 = (int) (trailX[idxB] - xLevelOffset);
            int y2 = (int) (trailY[idxB] - yLevelOffset);

            g2d.setStroke(new BasicStroke((float) Math.max(1.2, maxThick * ratio), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2d.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), (int) (ratio * 165)));
            g2d.drawLine(x1, y1, x2, y2);
        }
    }

    private Color getAccentColor() {
        return switch (mode) {
            case SNIPER -> new Color(175, 255, 120);
            case RICOCHET -> new Color(75, 245, 235);
            default -> new Color(85, 255, 155);
        };
    }

    @Override
    public Direction getKnockbackDirection() {
        return travelDirection;
    }

    @Override
    public Shape getShapeBounds() {
        return super.hitBox;
    }

    public Mode getMode() {
        return mode;
    }
}