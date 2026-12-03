package platformer.vfx.effects.particles.behaviors;

import platformer.vfx.effects.particles.DustParticle;
import platformer.vfx.effects.particles.ParticleBehavior;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.util.Random;

import static platformer.shared.constants.Constants.SCALE;

/**
 * High-velocity white-gold metallic sparks sprayed when steel strikes a shield, including a crisp floor ricochet bounce.
 */
public class BlockSparkBehavior implements ParticleBehavior {

    private static final Color[] STEEL_PALETTE = {
            new Color(255, 250, 220),
            new Color(255, 215, 115),
            new Color(255, 175, 70),
            new Color(210, 240, 255)
    };

    @Override
    public void init(DustParticle p, Random rand) {
        double length = (5.0 + rand.nextDouble() * 6.0) * SCALE;
        double thick = (1.2 + rand.nextDouble() * 1.0) * SCALE;
        p.getParticleShape().width = length;
        p.getParticleShape().height = thick;

        int bounceDir = (p.getFlipSign() != 0) ? -p.getFlipSign() : (rand.nextBoolean() ? 1 : -1);
        double baseAngle = (bounceDir > 0) ? 0.0 : Math.PI;
        double angle = baseAngle + (rand.nextDouble() - 0.5) * Math.toRadians(135.0);
        double speed = (2.2 + rand.nextDouble() * 2.8) * SCALE;

        p.setXSpeed(Math.cos(angle) * speed);
        p.setYSpeed(Math.sin(angle) * speed - (0.85 * SCALE));
        p.setGravity(0.11 * SCALE);
        p.setPulsePhase(p.getParticleShape().y + (18.0 + rand.nextDouble() * 10.0) * SCALE);
        p.setLineLength(0);

        p.setInitialAlpha(1.0f);
        p.setCurrentAlpha(1.0f);
        p.setAlphaFadeSpeed(0.032f + rand.nextFloat() * 0.016f);
        p.setParticleColor(STEEL_PALETTE[rand.nextInt(STEEL_PALETTE.length)]);
    }

    @Override
    public void update(DustParticle p) {
        p.getParticleShape().x += p.getXSpeed();
        p.getParticleShape().y += p.getYSpeed();
        p.setXSpeed(p.getXSpeed() * 0.96);
        p.setYSpeed(p.getYSpeed() + p.getGravity());

        if (p.getLineLength() == 0 && p.getParticleShape().y >= p.getPulsePhase() && p.getYSpeed() > 0) {
            p.setLineLength(1);
            p.getParticleShape().y = p.getPulsePhase();
            p.setYSpeed(-p.getYSpeed() * 0.45);
            p.setXSpeed(p.getXSpeed() * 0.75);
        }
    }

    @Override
    public void render(DustParticle p, Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        Graphics2D gSpark = (Graphics2D) g2d.create();
        gSpark.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        double cx = p.getParticleShape().x - xLevelOffset;
        double cy = p.getParticleShape().y - yLevelOffset;
        double angle = Math.atan2(p.getYSpeed(), p.getXSpeed());
        double speed = Math.hypot(p.getXSpeed(), p.getYSpeed());
        int len = Math.max(2, (int) (p.getParticleShape().width * Math.min(1.2, 0.4 + speed * 0.25)));
        int thick = Math.max(2, (int) p.getParticleShape().height);

        AffineTransform old = gSpark.getTransform();
        gSpark.translate(cx, cy);
        gSpark.rotate(angle);
        gSpark.fillRoundRect(-len / 2, -thick / 2, len, thick, thick, thick);
        gSpark.setTransform(old);
        gSpark.dispose();
    }
}