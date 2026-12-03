package platformer.gameplay.projectiles.types;

import platformer.engine.animation.SpriteManager;
import platformer.engine.audio.Audio;
import platformer.engine.audio.types.Sound;
import platformer.gameplay.entities.Direction;
import platformer.gameplay.entities.player.Player;
import platformer.world.gameObjects.ObjectManager;
import platformer.gameplay.projectiles.PRType;
import platformer.gameplay.projectiles.Projectile;

import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

import static platformer.shared.constants.Constants.*;

/**
 * High-visibility spirit arrow fired by Roric (STANDARD, SNIPER, or accelerating SURGE mode).
 */
public class RoricArrow extends Projectile {

    public enum Mode {
        STANDARD,
        SNIPER,
        SURGE
    }

    private static final int TRAIL_COUNT = 8;
    private static final int SURGE_CHARGE_TICKS = 16;

    private final BufferedImage image;
    private final Mode mode;
    private final double baseSpeed;
    private final Direction travelDirection;

    private int ageTicks = 0;
    private int surgeFlashTick = 0;
    private double surgeRingX = 0, surgeRingY = 0;

    private final double[] trailX = new double[TRAIL_COUNT];
    private final double[] trailY = new double[TRAIL_COUNT];
    private int trailCount = 0;
    private int trailHead = 0;

    public RoricArrow(int xPos, int yPos, Direction direction, double speedMultiplier, Mode mode) {
        super(PRType.RORIC_ARROW, direction);
        this.image = SpriteManager.getInstance().getRoricArrowImage();
        this.mode = mode;
        this.travelDirection = direction;
        double modeMult = (mode == Mode.SNIPER) ? 1.25 : 1.0;
        this.baseSpeed = RORIC_ARROW_SPEED * speedMultiplier * modeMult;
        initHitBox(xPos, yPos);
    }

    private void initHitBox(int xPos, int yPos) {
        int xOffset = (direction == Direction.RIGHT) ? RORIC_ARROW_OFFSET_X_RIGHT : RORIC_ARROW_OFFSET_X_LEFT;
        super.hitBox = new Rectangle2D.Double(xPos + xOffset, yPos + RORIC_ARROW_OFFSET_Y, ARROW_WID, ARROW_HEI);
    }

    @Override
    public void update(Player player, ObjectManager objectManager, int[][] levelData) {
        if (!alive) return;
        ageTicks++;
        if (surgeFlashTick > 0) surgeFlashTick--;
        recordTrail();

        double activeSpeed = baseSpeed;
        if (mode == Mode.SURGE) {
            if (ageTicks < SURGE_CHARGE_TICKS) {
                activeSpeed = baseSpeed * 0.30;
            }
            else if (ageTicks == SURGE_CHARGE_TICKS) {
                surgeRingX = hitBox.getCenterX();
                surgeRingY = hitBox.getCenterY();
                surgeFlashTick = 18;
                Audio.getInstance().getAudioPlayer().playSound(Sound.DASH);
                activeSpeed = baseSpeed * 1.55;
            }
            else activeSpeed = baseSpeed * 1.55;
        }

        double xDir = (travelDirection == Direction.LEFT) ? -1.0 : 1.0;
        hitBox.x += xDir * activeSpeed;
    }

    @Override
    public boolean isDeflectableByArenaShield() {
        return true;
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
        int glowR = scale(mode == Mode.SNIPER || (mode == Mode.SURGE && ageTicks >= SURGE_CHARGE_TICKS) ? 6.5 : 4.5);
        g2d.setColor(new Color(tipColor.getRed(), tipColor.getGreen(), tipColor.getBlue(), 165));
        g2d.fillOval(tipX - glowR, tipY - glowR, glowR * 2, glowR * 2);
        g2d.setColor(new Color(245, 255, 235, 235));
        int coreR = Math.max(2, scale(2.0));
        g2d.fillOval(tipX - coreR, tipY - coreR, coreR * 2, coreR * 2);

        if (surgeFlashTick > 0) {
            float life = surgeFlashTick / 18.0f;
            int rx = (int) (surgeRingX - xLevelOffset);
            int ry = (int) (surgeRingY - yLevelOffset);
            int rw = scale(5 + (1.0f - life) * 10);
            int rh = scale(12 + (1.0f - life) * 20);
            g2d.setColor(new Color(90, 255, 235, (int) (life * 220)));
            g2d.setStroke(new BasicStroke(2.2f * SCALE * life));
            g2d.drawOval(rx - rw / 2, ry - rh / 2, rw, rh);
        }

        g2d.dispose();
        renderHitBox(g, xLevelOffset, yLevelOffset, Color.MAGENTA);
    }

    private void renderCometTrail(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        if (trailCount < 2) return;
        Color accent = getAccentColor();
        double maxThick = (mode == Mode.SNIPER || mode == Mode.SURGE ? 4.2 : 2.8) * SCALE;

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
            case SURGE -> new Color(75, 245, 235);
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