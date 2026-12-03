package platformer.vfx.effects.particles.behaviors;

import platformer.vfx.effects.particles.DustParticle;
import platformer.vfx.effects.particles.ParticleBehavior;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.util.Random;

import static platformer.shared.constants.Constants.SCALE;

/**
 * Renders high-velocity crimson and molten-gold critical impact streaks aligned along their flight vector.
 */
public class CriticalHitBehavior implements ParticleBehavior {

    private static final Color[] CRIT_PALETTE = {
            new Color(255, 70, 40),
            new Color(255, 165, 35),
            new Color(255, 225, 95)
    };

    @Override
    public void init(DustParticle p, Random rand) {
        double streakLen = (9.0 + rand.nextDouble() * 9.0) * SCALE;
        double streakThick = (1.6 + rand.nextDouble() * 1.4) * SCALE;
        p.setParticleShape(new Rectangle2D.Double(p.getParticleShape().x, p.getParticleShape().y, streakLen, streakThick));
        p.setParticleColor(CRIT_PALETTE[rand.nextInt(CRIT_PALETTE.length)]);

        int dir = p.getFlipSign();
        double angle;
        if (dir != 0 && rand.nextDouble() < 0.70) {
            double base = (dir > 0) ? 0.0 : Math.PI;
            angle = base + (rand.nextDouble() - 0.5) * Math.toRadians(115.0);
        }
        else {
            angle = rand.nextDouble() * Math.PI * 2.0;
        }

        double speed = (2.6 + rand.nextDouble() * 3.2) * SCALE;
        p.setXSpeed(Math.cos(angle) * speed);
        p.setYSpeed(Math.sin(angle) * speed - (0.55 * SCALE));
        p.setGravity(0.075 * SCALE);
        p.setAlphaFadeSpeed(0.034f + rand.nextFloat() * 0.015f);
        p.setInitialAlpha(1.0f);
        p.setCurrentAlpha(1.0f);
    }

    @Override
    public void update(DustParticle p) {
        p.getParticleShape().x += p.getXSpeed();
        p.getParticleShape().y += p.getYSpeed();
        p.setXSpeed(p.getXSpeed() * 0.94);
        p.setYSpeed(p.getYSpeed() + p.getGravity());
    }

    @Override
    public void render(DustParticle p, Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        Graphics2D gCrit = (Graphics2D) g2d.create();
        gCrit.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        double cx = p.getParticleShape().x - xLevelOffset;
        double cy = p.getParticleShape().y - yLevelOffset;
        double speed = Math.hypot(p.getXSpeed(), p.getYSpeed());
        double angle = Math.atan2(p.getYSpeed(), p.getXSpeed());
        int len = Math.max(3, (int) (p.getParticleShape().width * Math.min(1.25, 0.45 + speed * 0.22)));
        int thick = Math.max(2, (int) p.getParticleShape().height);

        AffineTransform old = gCrit.getTransform();
        gCrit.translate(cx, cy);
        gCrit.rotate(angle);

        gCrit.fillRoundRect(-len / 2, -thick / 2, len, thick, thick, thick);
        int coreAlpha = Math.max(0, Math.min(255, (int) (p.getCurrentAlpha() * 245)));
        gCrit.setColor(new Color(255, 250, 225, coreAlpha));
        gCrit.fillRect(-len / 3, -Math.max(1, thick / 4), Math.max(2, (len * 2) / 3), Math.max(1, thick / 2));

        gCrit.setTransform(old);
        gCrit.dispose();
    }
}