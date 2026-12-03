package platformer.vfx.effects.particles.behaviors;

import platformer.vfx.effects.particles.DustParticle;
import platformer.vfx.effects.particles.ParticleBehavior;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.util.Random;

import static platformer.shared.constants.Constants.SCALE;

/**
 * Renders heel-skid friction puffs and ground scrape sparks kicked forward when sliding back from a heavy parry.
 */
public class ParrySkidBehavior implements ParticleBehavior {

    private static final Color[] SKID_DUST = {
            new Color(170, 185, 168),
            new Color(145, 158, 142),
            new Color(185, 175, 150)
    };

    @Override
    public void init(DustParticle p, Random rand) {
        int forwardDir = (p.getFlipSign() != 0) ? p.getFlipSign() : 1;
        boolean isSpark = rand.nextDouble() < 0.40;

        if (isSpark) {
            p.setLineLength(1);
            p.getParticleShape().width = (4.5 + rand.nextDouble() * 4.0) * SCALE;
            p.getParticleShape().height = (1.3 + rand.nextDouble() * 0.9) * SCALE;
            p.setXSpeed(forwardDir * (1.2 + rand.nextDouble() * 1.6) * SCALE);
            p.setYSpeed(-(0.6 + rand.nextDouble() * 1.1) * SCALE);
            p.setGravity(0.08 * SCALE);
            p.setInitialAlpha(0.95f);
            p.setCurrentAlpha(0.95f);
            p.setAlphaFadeSpeed(0.045f);
            p.setParticleColor(rand.nextBoolean() ? new Color(255, 225, 130) : new Color(255, 250, 215));
        }
        else {
            p.setLineLength(0);
            double size = (4.2 + rand.nextDouble() * 3.4) * SCALE;
            p.getParticleShape().width = size;
            p.getParticleShape().height = size * 0.75;
            p.getParticleShape().y -= size * 0.4;
            p.setXSpeed(forwardDir * (0.4 + rand.nextDouble() * 0.85) * SCALE);
            p.setYSpeed(-(0.25 + rand.nextDouble() * 0.45) * SCALE);
            p.setGravity(-0.004 * SCALE);
            p.setInitialAlpha(0.65f);
            p.setCurrentAlpha(0.65f);
            p.setAlphaFadeSpeed(0.024f);
            p.setParticleColor(SKID_DUST[rand.nextInt(SKID_DUST.length)]);
        }
    }

    @Override
    public void update(DustParticle p) {
        p.getParticleShape().x += p.getXSpeed();
        p.getParticleShape().y += p.getYSpeed();
        p.setXSpeed(p.getXSpeed() * 0.92);
        p.setYSpeed(p.getYSpeed() + p.getGravity());

        if (p.getLineLength() == 0) {
            double grow = 0.20 * SCALE;
            p.getParticleShape().x -= grow * 0.5;
            p.getParticleShape().y -= grow * 0.35;
            p.getParticleShape().width += grow;
            p.getParticleShape().height += grow * 0.7;
        }
    }

    @Override
    public void render(DustParticle p, Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        Graphics2D gSkid = (Graphics2D) g2d.create();
        gSkid.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        double cx = p.getParticleShape().x - xLevelOffset;
        double cy = p.getParticleShape().y - yLevelOffset;
        int w = Math.max(2, (int) p.getParticleShape().width);
        int h = Math.max(2, (int) p.getParticleShape().height);

        if (p.getLineLength() == 1) {
            AffineTransform old = gSkid.getTransform();
            double angle = Math.atan2(p.getYSpeed(), p.getXSpeed());
            gSkid.translate(cx, cy);
            gSkid.rotate(angle);
            gSkid.fillRoundRect(-w / 2, -h / 2, w, h, h, h);
            gSkid.setTransform(old);
        }
        else {
            gSkid.fillOval((int) (cx - w / 2.0), (int) (cy - h / 2.0), w, h);
        }
        gSkid.dispose();
    }
}