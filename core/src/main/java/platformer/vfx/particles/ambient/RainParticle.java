package platformer.vfx.particles.ambient;

import java.awt.*;
import java.util.Random;

import static platformer.shared.constants.Constants.GAME_HEIGHT;
import static platformer.shared.constants.Constants.GAME_WIDTH;
import static platformer.shared.constants.Constants.SCALE;

/**
 * Represents a single raindrop particle with parallax depth and dynamic storm wind slant.
 */
public class RainParticle {

    private double x, y;
    private final double baseYSpeed;
    private final double baseLength;
    private final float depth;
    private final Color normalColor;
    private final Color stormColor;
    private final Random rand = new Random();

    public RainParticle() {
        this.depth = 0.45f + rand.nextFloat() * 0.55f;
        this.baseLength = (rand.nextInt(10) + 12) * SCALE * depth;
        this.baseYSpeed = (rand.nextDouble() * 3.0 + 3.5) * SCALE * (0.65 + depth * 0.55);
        int baseAlpha = (int) (75 + depth * 115);
        this.normalColor = new Color(170, 195, 230, baseAlpha);
        this.stormColor = new Color(155, 235, 215, Math.min(240, baseAlpha + 30));
        reset(true);
    }

    private void reset(boolean isInitial) {
        this.x = rand.nextInt(GAME_WIDTH + (int) (180 * SCALE));
        if (isInitial) this.y = rand.nextInt(GAME_HEIGHT);
        else this.y = -baseLength - rand.nextInt(GAME_HEIGHT / 3 + 1);
    }

    /**
     * Updates the raindrop's position using the current intensity and horizontal wind drift.
     *
     * @param intensity Current rain intensity multiplier.
     * @param windX     Horizontal velocity imparted by wind.
     */
    public void update(double intensity, double windX) {
        double speedScale = 0.65 + (intensity * 0.38);
        x += windX * depth;
        y += baseYSpeed * speedScale;

        if (y > GAME_HEIGHT + baseLength) {
            reset(false);
        }
        else if (x < -baseLength * 2) {
            x = GAME_WIDTH + rand.nextInt((int) (80 * SCALE));
        }
        else if (x > GAME_WIDTH + baseLength * 2) {
            x = -rand.nextInt((int) (80 * SCALE));
        }
    }

    /**
     * Renders the raindrop aligned with its actual velocity vector.
     */
    public void render(Graphics2D g2d, double intensity, double windX) {
        render(g2d, intensity, windX, intensity >= 1.8);
    }

    /**
     * Renders the raindrop aligned with its velocity vector with optional emerald storm tinting.
     */
    public void render(Graphics2D g2d, double intensity, double windX, boolean emeraldTint) {
        double lenScale = 0.72 + intensity * 0.28;
        double vy = baseYSpeed * (0.65 + intensity * 0.38);
        double vx = windX * depth;
        double speed = Math.hypot(vx, vy);
        if (speed < 0.001) return;

        double dx = (vx / speed) * (baseLength * lenScale);
        double dy = (vy / speed) * (baseLength * lenScale);

        g2d.setColor(emeraldTint ? stormColor : normalColor);
        g2d.drawLine((int) x, (int) y, (int) (x + dx), (int) (y + dy));
    }

    public boolean isForeground() {
        return depth >= 0.72f;
    }
}