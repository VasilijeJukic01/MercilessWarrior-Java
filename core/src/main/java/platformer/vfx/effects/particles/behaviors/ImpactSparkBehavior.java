package platformer.vfx.effects.particles.behaviors;

import platformer.vfx.effects.particles.DustParticle;
import platformer.vfx.effects.particles.ParticleBehavior;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.util.Random;

import static platformer.shared.constants.Constants.SCALE;

/**
 * Renders directional, velocity-stretched hot impact sparks with ballistic gravity and glowing cores.
 */
public class ImpactSparkBehavior implements ParticleBehavior {

    private static final Color[] SPARK_PALETTE = {
            new Color(255, 245, 195),
            new Color(255, 200, 95),
            new Color(255, 145, 50),
            new Color(145, 245, 255)
    };

    @Override
    public void init(DustParticle p, Random rand) {
        double thick = (1.3 + rand.nextDouble() * 1.1) * SCALE;
        double length = (5.5 + rand.nextDouble() * 6.5) * SCALE;
        p.getParticleShape().width = length;
        p.getParticleShape().height = thick;

        int dir = p.getFlipSign();
        double angle;
        if (dir != 0 && rand.nextDouble() < 0.78) {
            double baseAngle = (dir > 0) ? 0.0 : Math.PI;
            angle = baseAngle + (rand.nextDouble() - 0.5) * Math.toRadians(95.0);
        }
        else {
            angle = rand.nextDouble() * Math.PI * 2.0;
        }

        double speed = (2.1 + rand.nextDouble() * 2.8) * SCALE;
        p.setXSpeed(Math.cos(angle) * speed);
        p.setYSpeed(Math.sin(angle) * speed - (0.45 * SCALE));
        p.setGravity(0.085 * SCALE);
        p.setInitialAlpha(1.0f);
        p.setCurrentAlpha(1.0f);
        p.setAlphaFadeSpeed(0.036f + rand.nextFloat() * 0.018f);
        p.setParticleColor(SPARK_PALETTE[rand.nextInt(SPARK_PALETTE.length)]);
    }

    @Override
    public void update(DustParticle p) {
        p.getParticleShape().x += p.getXSpeed();
        p.getParticleShape().y += p.getYSpeed();
        p.setXSpeed(p.getXSpeed() * 0.95);
        p.setYSpeed(p.getYSpeed() + p.getGravity());
    }

    @Override
    public void render(DustParticle p, Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        Graphics2D gSpark = (Graphics2D) g2d.create();
        gSpark.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        double cx = p.getParticleShape().x - xLevelOffset;
        double cy = p.getParticleShape().y - yLevelOffset;
        double speed = Math.hypot(p.getXSpeed(), p.getYSpeed());
        double angle = Math.atan2(p.getYSpeed(), p.getXSpeed());
        double len = Math.max(2.5 * SCALE, p.getParticleShape().width * Math.min(1.25, 0.45 + speed * 0.22));
        double thick = Math.max(1.2, p.getParticleShape().height);

        AffineTransform old = gSpark.getTransform();
        gSpark.translate(cx, cy);
        gSpark.rotate(angle);

        int ilen = Math.max(2, (int) len);
        int ithick = Math.max(2, (int) thick);
        gSpark.fillRoundRect(-ilen / 2, -ithick / 2, ilen, ithick, ithick, ithick);

        int coreAlpha = Math.max(0, Math.min(255, (int) (p.getCurrentAlpha() * 235)));
        gSpark.setColor(new Color(255, 255, 245, coreAlpha));
        gSpark.fillRect(-ilen / 3, -Math.max(1, ithick / 4), Math.max(2, (ilen * 2) / 3), Math.max(1, ithick / 2));

        gSpark.setTransform(old);
        gSpark.dispose();
    }
}