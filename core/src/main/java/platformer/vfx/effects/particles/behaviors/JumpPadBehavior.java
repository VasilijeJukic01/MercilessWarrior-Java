package platformer.vfx.effects.particles.behaviors;

import platformer.vfx.effects.particles.DustParticle;
import platformer.vfx.effects.particles.ParticleBehavior;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.util.Random;

import static platformer.shared.constants.Constants.SCALE;

/**
 * Multi-layered kinetic particle behavior for Jump Pads, combining velocity-stretched cyan/white
 * launch streaks, rising runic diamond motes, and outward-curling base air-cushion puffs.
 */
public class JumpPadBehavior implements ParticleBehavior {

    private static final Color[] STREAK_PALETTE = {
            new Color(115, 248, 255),
            new Color(55, 215, 245),
            new Color(210, 252, 255)
    };

    private static final Color[] MOTE_PALETTE = {
            new Color(85, 245, 255),
            new Color(145, 255, 235),
            new Color(220, 255, 255)
    };

    private static final Color[] PUFF_PALETTE = {
            new Color(155, 235, 248),
            new Color(115, 210, 235),
            new Color(195, 248, 255)
    };

    @Override
    public void init(DustParticle p, Random rand) {
        double spreadX = (rand.nextDouble() - 0.5) * (18.0 * SCALE);
        p.getParticleShape().x += spreadX;

        if (p.getFlipSign() == 1) {
            initSlipstreamStreak(p, rand);
            return;
        }

        double roll = rand.nextDouble();
        if (roll < 0.52) {
            initLaunchStreak(p, rand, spreadX);
        }
        else if (roll < 0.80) {
            initRunicDiamond(p, rand);
        }
        else {
            initRimPuff(p, rand, spreadX);
        }
    }

    private void initLaunchStreak(DustParticle p, Random rand, double spreadX) {
        p.setLineLength(0);
        double thick = (1.3 + rand.nextDouble() * 1.1) * SCALE;
        double length = (8.0 + rand.nextDouble() * 9.5) * SCALE;
        p.getParticleShape().width = thick;
        p.getParticleShape().height = length;

        p.setXSpeed(spreadX * 0.045);
        p.setYSpeed(-(2.4 + rand.nextDouble() * 2.4) * SCALE);
        p.setGravity(0.055 * SCALE);
        p.setInitialAlpha(0.95f);
        p.setCurrentAlpha(0.95f);
        p.setAlphaFadeSpeed(0.028f + rand.nextFloat() * 0.014f);
        p.setParticleColor(STREAK_PALETTE[rand.nextInt(STREAK_PALETTE.length)]);
    }

    private void initSlipstreamStreak(DustParticle p, Random rand) {
        p.setLineLength(0);
        double thick = (1.1 + rand.nextDouble() * 0.8) * SCALE;
        double length = (6.5 + rand.nextDouble() * 6.5) * SCALE;
        p.getParticleShape().width = thick;
        p.getParticleShape().height = length;

        p.setXSpeed((rand.nextDouble() - 0.5) * 0.25 * SCALE);
        p.setYSpeed(-(0.6 + rand.nextDouble() * 0.9) * SCALE);
        p.setGravity(0.04 * SCALE);
        p.setInitialAlpha(0.75f);
        p.setCurrentAlpha(0.75f);
        p.setAlphaFadeSpeed(0.045f);
        p.setParticleColor(STREAK_PALETTE[rand.nextInt(STREAK_PALETTE.length)]);
    }

    private void initRunicDiamond(DustParticle p, Random rand) {
        p.setLineLength(1);
        double size = (2.6 + rand.nextDouble() * 2.2) * SCALE;
        p.getParticleShape().width = size;
        p.getParticleShape().height = size * 1.35;

        p.setXSpeed((rand.nextDouble() - 0.5) * 0.35 * SCALE);
        p.setYSpeed(-(1.1 + rand.nextDouble() * 1.4) * SCALE);
        p.setGravity(0.015 * SCALE);
        p.setPulsePhase(rand.nextDouble() * Math.PI * 2.0);
        p.setAngle(0.05 + rand.nextDouble() * 0.06);
        p.setInitialAlpha(0.92f);
        p.setCurrentAlpha(0.92f);
        p.setAlphaFadeSpeed(0.018f + rand.nextFloat() * 0.010f);
        p.setParticleColor(MOTE_PALETTE[rand.nextInt(MOTE_PALETTE.length)]);
    }

    private void initRimPuff(DustParticle p, Random rand, double spreadX) {
        p.setLineLength(2);
        double size = (4.2 + rand.nextDouble() * 3.2) * SCALE;
        p.getParticleShape().width = size;
        p.getParticleShape().height = size * 0.65;
        p.getParticleShape().y -= size * 0.25;

        double dir = (Math.abs(spreadX) < 0.5) ? (rand.nextBoolean() ? 1.0 : -1.0) : Math.signum(spreadX);
        p.setXSpeed(dir * (0.75 + rand.nextDouble() * 1.15) * SCALE);
        p.setYSpeed(-(0.20 + rand.nextDouble() * 0.35) * SCALE);
        p.setGravity(-0.004 * SCALE);
        p.setInitialAlpha(0.58f);
        p.setCurrentAlpha(0.58f);
        p.setAlphaFadeSpeed(0.020f);
        p.setParticleColor(PUFF_PALETTE[rand.nextInt(PUFF_PALETTE.length)]);
    }

    @Override
    public void update(DustParticle p) {
        p.getParticleShape().x += p.getXSpeed();
        p.getParticleShape().y += p.getYSpeed();
        p.setYSpeed(p.getYSpeed() + p.getGravity());

        if (p.getLineLength() == 1) {
            p.setPulsePhase(p.getPulsePhase() + p.getAngle());
            p.getParticleShape().x += Math.sin(p.getPulsePhase()) * (0.18 * SCALE);
        }
        else if (p.getLineLength() == 2) {
            p.setXSpeed(p.getXSpeed() * 0.92);
            double growX = 0.22 * SCALE;
            double growY = 0.12 * SCALE;
            p.getParticleShape().x -= growX * 0.5;
            p.getParticleShape().y -= growY * 0.5;
            p.getParticleShape().width += growX;
            p.getParticleShape().height += growY;
        }
        else {
            p.setXSpeed(p.getXSpeed() * 0.96);
        }
    }

    @Override
    public void render(DustParticle p, Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        Graphics2D gPad = (Graphics2D) g2d.create();
        gPad.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        double cx = p.getParticleShape().x - xLevelOffset;
        double cy = p.getParticleShape().y - yLevelOffset;
        int alpha = Math.max(0, Math.min(255, (int) (p.getCurrentAlpha() * 255)));

        if (p.getLineLength() == 1) {
            double hw = p.getParticleShape().width * 0.5;
            double hh = p.getParticleShape().height * 0.5;
            int haloR = Math.max(3, (int) (hw * 2.6));
            Color base = p.getParticleColor();
            gPad.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), alpha / 3));
            gPad.fillOval((int) (cx - haloR), (int) (cy - haloR), haloR * 2, haloR * 2);

            Path2D.Double diamond = new Path2D.Double();
            diamond.moveTo(cx, cy - hh);
            diamond.lineTo(cx + hw, cy);
            diamond.lineTo(cx, cy + hh);
            diamond.lineTo(cx - hw, cy);
            diamond.closePath();
            gPad.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), alpha));
            gPad.fill(diamond);

            gPad.setColor(new Color(255, 255, 255, Math.min(255, (int) (alpha * 0.9))));
            gPad.fillRect((int) cx - 1, (int) cy - 1, 2, 2);
        }
        else if (p.getLineLength() == 2) {
            int w = Math.max(2, (int) p.getParticleShape().width);
            int h = Math.max(2, (int) p.getParticleShape().height);
            gPad.fillOval((int) (cx - w / 2.0), (int) (cy - h / 2.0), w, h);
        }
        else {
            double speed = Math.hypot(p.getXSpeed(), p.getYSpeed());
            double angle = Math.atan2(p.getYSpeed(), p.getXSpeed()) - Math.PI / 2.0;
            int w = Math.max(2, (int) p.getParticleShape().width);
            int h = Math.max(3, (int) (p.getParticleShape().height * Math.min(1.3, 0.45 + speed * 0.24)));

            AffineTransform old = gPad.getTransform();
            gPad.translate(cx, cy);
            gPad.rotate(angle);
            gPad.fillRoundRect(-w / 2, -h / 2, w, h, w, w);

            gPad.setColor(new Color(245, 254, 255, Math.min(255, (int) (alpha * 0.92))));
            int cw = Math.max(1, w / 2);
            int ch = Math.max(2, (h * 2) / 3);
            gPad.fillRect(-cw / 2, -ch / 2, cw, ch);
            gPad.setTransform(old);
        }

        gPad.dispose();
    }
}