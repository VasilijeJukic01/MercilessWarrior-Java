package platformer.gameplay.spells.types;

import platformer.engine.animation.SpriteManager;
import platformer.engine.core.config.BalanceManager;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.effects.ScreenShakeEvent;
import platformer.gameplay.entities.Direction;
import platformer.gameplay.entities.player.Player;
import platformer.gameplay.entities.player.PlayerAction;
import platformer.gameplay.spells.Spell;
import platformer.gameplay.spells.SpellType;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

import static platformer.shared.constants.Constants.*;

/**
 * Multi-layered procedural emerald plasma beam fired by Roric.
 */
public class RoricBeam extends Spell {

    private static final int HORIZONTAL_DURATION = 74;
    private static final int SWEEP_TELEGRAPH_TICKS = 85;
    private static final int SWEEP_ACTIVE_TICKS = 145;
    private static final int SAMPLE_POINTS = 24;

    private final Direction direction;
    private final boolean sweeping;
    private final boolean orbEmitter;
    private final double originX, originY;
    private final double groundWorldY;

    private int lifeTick = 0;
    private double orbSpinAngle = 0.0;
    private int orbFrameTick = 0;
    private int orbFrameIdx = 0;
    private boolean hasHitPlayer = false;
    private double currentAngle;
    private final double startAngle;
    private final double endAngle;
    private final Line2D.Double sweepCollisionLine = new Line2D.Double();

    public RoricBeam(SpellType spellType, int xPos, int yPos, Direction direction, boolean sweeping) {
        this(spellType, xPos, yPos, direction, sweeping, GAME_HEIGHT);
    }

    public RoricBeam(SpellType spellType, int xPos, int yPos, Direction direction, boolean sweeping, double groundWorldY) {
        super(spellType, xPos, yPos, RORIC_BEAM_WID, RORIC_BEAM_HEI);
        this.direction = direction;
        this.sweeping = sweeping;
        this.orbEmitter = false;
        this.groundWorldY = groundWorldY;
        this.originX = (direction == Direction.RIGHT) ? (xPos + scale(15)) : (xPos + scale(2));
        this.originY = yPos + scale(21);

        if (direction == Direction.LEFT) {
            this.startAngle = sweeping ? (Math.PI - Math.toRadians(68.0)) : Math.PI;
            this.endAngle = sweeping ? (Math.PI - Math.toRadians(18.0)) : Math.PI;
        }
        else {
            this.startAngle = sweeping ? Math.toRadians(68.0) : 0.0;
            this.endAngle = sweeping ? Math.toRadians(18.0) : 0.0;
        }
        this.currentAngle = this.startAngle;
        initHitBox();
    }

    /**
     * Corner Celestial-Orb Sweeping Prism Beam constructor.
     * Materializes a spinning Celestial Orb at (orbX, orbY) that charges and sweeps from startAngleRad to endAngleRad.
     */
    public RoricBeam(double orbX, double orbY, double startAngleRad, double endAngleRad, double groundWorldY, Direction knockbackDir) {
        super(SpellType.RORIC_BEAM, (int) orbX, (int) orbY, RORIC_BEAM_WID, RORIC_BEAM_HEI);
        this.direction = knockbackDir;
        this.sweeping = true;
        this.orbEmitter = true;
        this.originX = orbX;
        this.originY = orbY;
        this.groundWorldY = groundWorldY;
        this.startAngle = startAngleRad;
        this.endAngle = endAngleRad;
        this.currentAngle = startAngleRad;
        initHitBox();
    }

    private void initHitBox() {
        double beamX = (direction == Direction.LEFT) ? (originX - RORIC_BEAM_WID) : originX;
        super.hitBox = new Rectangle2D.Double(beamX, originY - (RORIC_BEAM_HB_HEI / 2.0), RORIC_BEAM_WID, RORIC_BEAM_HB_HEI);
    }

    private double computeBeamLength(double angle) {
        if (!sweeping) return RORIC_BEAM_WID;
        double sinA = Math.sin(angle);
        if (sinA > 0.05 && groundWorldY > originY) {
            double distToFloor = (groundWorldY - originY) / sinA;
            return Math.min(RORIC_BEAM_WID * 1.4, Math.max(TILES_SIZE, distToFloor));
        }
        return RORIC_BEAM_WID;
    }

    @Override
    public void update(Player player) {
        if (!active) return;
        lifeTick++;

        if (orbEmitter) {
            orbSpinAngle += (lifeTick <= SWEEP_TELEGRAPH_TICKS) ? 0.08 : 0.14;
            orbFrameTick++;
            if (orbFrameTick >= 8) {
                orbFrameTick = 0;
                BufferedImage[] orbFrames = SpriteManager.getInstance().getRoricProjectileAnimations()[2];
                if (orbFrames != null && orbFrames.length > 0) {
                    orbFrameIdx = (orbFrameIdx + 1) % orbFrames.length;
                }
            }
        }

        if (sweeping) updateSweepingBeam(player);
        else updateHorizontalBeam(player);
    }

    private void updateHorizontalBeam(Player player) {
        if (lifeTick == 1) {
            EventBus.getInstance().publish(new ScreenShakeEvent(15, 9.5));
        }

        if (!hasHitPlayer && lifeTick >= 3 && lifeTick <= 44) {
            if (hitBox.intersects(player.getHitBox())) {
                player.changeHealth(-BalanceManager.getInstance().getCombat().getRoricBeamSpellDamage(), this);
                hasHitPlayer = true;
            }
        }

        if (lifeTick >= HORIZONTAL_DURATION) active = false;
    }

    private void updateSweepingBeam(Player player) {
        if (lifeTick <= SWEEP_TELEGRAPH_TICKS) {
            currentAngle = startAngle;
            return;
        }

        int activeTick = lifeTick - SWEEP_TELEGRAPH_TICKS;
        if (activeTick == 1) {
            EventBus.getInstance().publish(new ScreenShakeEvent(16, 9.0));
        }

        double t = Math.min(1.0, (double) activeTick / SWEEP_ACTIVE_TICKS);
        double eased = t * t * (3.0 - 2.0 * t);
        currentAngle = startAngle + (endAngle - startAngle) * eased;

        if (!hasHitPlayer && activeTick >= 6 && activeTick <= SWEEP_ACTIVE_TICKS - 14) {
            if (player.checkAction(PlayerAction.DASH)) {
                return;
            }
            double len = computeBeamLength(currentAngle);
            double endX = originX + Math.cos(currentAngle) * len;
            double endY = originY + Math.sin(currentAngle) * len;
            sweepCollisionLine.setLine(originX, originY, endX, endY);

            double pad = 4.0 * SCALE;
            Rectangle2D.Double pBox = player.getHitBox();
            Rectangle2D.Double expanded = new Rectangle2D.Double(pBox.x - pad, pBox.y - pad, pBox.width + pad * 2.0, pBox.height + pad * 2.0);
            if (sweepCollisionLine.intersects(expanded)) {
                player.changeHealth(-BalanceManager.getInstance().getCombat().getRoricBeamSpellDamage(), this);
                hasHitPlayer = true;
            }
        }
        if (activeTick >= SWEEP_ACTIVE_TICKS) active = false;
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (!isActive()) return;

        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int groundScreenY = (int) Math.round(groundWorldY - yLevelOffset);
        if (sweeping && groundScreenY > 0) {
            g2d.clipRect(0, 0, GAME_WIDTH, groundScreenY);
        }
        double sx = originX - xLevelOffset;
        double sy = originY - yLevelOffset;

        if (sweeping && lifeTick <= SWEEP_TELEGRAPH_TICKS) renderSweepTelegraph(g2d, sx, sy);
        else {
            float envelope = computeBeamEnvelope();
            if (envelope > 0.02f) {
                double len = computeBeamLength(currentAngle);
                renderPlasmaBeam(g2d, sx, sy, currentAngle, len, envelope);
                if (sweeping) {
                    double hitX = sx + Math.cos(currentAngle) * len;
                    double hitY = sy + Math.sin(currentAngle) * len;
                    renderFloorImpactCrest(g2d, hitX, hitY, envelope);
                }
            }
        }
        if (orbEmitter) renderCornerCelestialOrb(g2d, sx, sy);
        g2d.dispose();
        if (!sweeping) {
            hitBoxRenderer(g, xLevelOffset, yLevelOffset, Color.CYAN);
        }
    }

    /**
     * Renders the spinning pixel-art Celestial Orb emitter at the corner beam origin with a glowing emerald halo.
     */
    private void renderCornerCelestialOrb(Graphics2D g2d, double sx, double sy) {
        float scaleIn = Math.min(1.0f, lifeTick / 16.0f);
        float scaleOut = 1.0f;
        if (lifeTick > SWEEP_TELEGRAPH_TICKS + SWEEP_ACTIVE_TICKS - 18) {
            scaleOut = Math.max(0.0f, (SWEEP_TELEGRAPH_TICKS + SWEEP_ACTIVE_TICKS - lifeTick) / 18.0f);
        }
        float orbScale = Math.min(scaleIn, scaleOut);
        if (orbScale <= 0.02f) return;

        int haloR = Math.max(6, (int) (34.0 * SCALE * orbScale));
        RadialGradientPaint halo = new RadialGradientPaint(
                new Point2D.Double(sx, sy), haloR,
                new float[]{0.0f, 0.5f, 1.0f},
                new Color[]{new Color(235, 255, 225, (int) (220 * orbScale)), new Color(75, 255, 165, (int) (155 * orbScale)), new Color(10, 120, 70, 0)}
        );
        g2d.setPaint(halo);
        g2d.fillOval((int) (sx - haloR), (int) (sy - haloR), haloR * 2, haloR * 2);

        BufferedImage[] orbFrames = SpriteManager.getInstance().getRoricProjectileAnimations()[2];
        if (orbFrames != null && orbFrames.length > 0) {
            BufferedImage frame = orbFrames[orbFrameIdx % orbFrames.length];
            int w = (int) (CELESTIAL_ORB_WID * 1.35 * orbScale);
            int h = (int) (CELESTIAL_ORB_HEI * 1.35 * orbScale);

            AffineTransform old = g2d.getTransform();
            g2d.translate(sx, sy);
            g2d.rotate(orbSpinAngle);
            g2d.drawImage(frame, -w / 2, -h / 2, w, h, null);
            g2d.setTransform(old);
        }
    }

    private float computeBeamEnvelope() {
        if (sweeping) {
            int activeTick = lifeTick - SWEEP_TELEGRAPH_TICKS;
            if (activeTick < 8) return activeTick / 8.0f;
            int remaining = SWEEP_ACTIVE_TICKS - activeTick;
            if (remaining < 18) return Math.max(0.0f, remaining / 18.0f);
            return 1.0f;
        }
        else {
            if (lifeTick < 6) return lifeTick / 6.0f;
            int remaining = HORIZONTAL_DURATION - lifeTick;
            if (remaining < 22) return Math.max(0.0f, remaining / 22.0f);
            return 1.0f;
        }
    }

    private void renderSweepTelegraph(Graphics2D g2d, double sx, double sy) {
        float progress = (float) lifeTick / SWEEP_TELEGRAPH_TICKS;
        double len = computeBeamLength(startAngle);
        double endX = sx + Math.cos(startAngle) * len;
        double endY = sy + Math.sin(startAngle) * len;

        int glowAlpha = (int) (75 + 145 * progress);
        g2d.setColor(new Color(85, 255, 165, glowAlpha));
        g2d.setStroke(new BasicStroke((3.4f - progress * 1.8f) * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2d.drawLine((int) sx, (int) sy, (int) endX, (int) endY);

        g2d.setColor(new Color(245, 255, 225, Math.min(255, glowAlpha + 50)));
        g2d.setStroke(new BasicStroke(1.1f * SCALE));
        g2d.drawLine((int) sx, (int) sy, (int) endX, (int) endY);
    }

    private void renderPlasmaBeam(Graphics2D g2d, double sx, double sy, double angle, double len, float envelope) {
        AffineTransform oldTx = g2d.getTransform();
        g2d.translate(sx, sy);
        g2d.rotate(angle);

        double pulse = 1.0 + 0.12 * Math.sin(lifeTick * 0.55);
        double outerHalf = (14.5 * SCALE) * envelope * pulse;
        double midHalf = (8.2 * SCALE) * envelope * pulse;
        double coreHalf = (3.8 * SCALE) * envelope;

        drawUndulatingRibbon(g2d, len, outerHalf, 0.045, 1.8 * SCALE, new Color(25, 215, 115, (int) (95 * envelope)));
        drawUndulatingRibbon(g2d, len, midHalf, 0.075, 1.2 * SCALE, new Color(110, 255, 165, (int) (205 * envelope)));
        drawUndulatingRibbon(g2d, len, coreHalf, 0.095, 0.5 * SCALE, new Color(245, 255, 235, (int) (245 * envelope)));

        g2d.setTransform(oldTx);
    }

    private void renderFloorImpactCrest(Graphics2D g2d, double hitX, double hitY, float envelope) {
        int crestR = Math.max(6, (int) (26.0 * SCALE * envelope));
        RadialGradientPaint impact = new RadialGradientPaint(
                new Point2D.Double(hitX, hitY), crestR,
                new float[]{0.0f, 0.45f, 1.0f},
                new Color[]{new Color(250, 255, 235, (int) (235 * envelope)), new Color(85, 255, 160, (int) (170 * envelope)), new Color(15, 140, 75, 0)}
        );
        g2d.setPaint(impact);
        g2d.fillArc((int) (hitX - crestR), (int) (hitY - crestR), crestR * 2, crestR * 2, 0, 180);
    }

    private void drawUndulatingRibbon(Graphics2D g2d, double length, double halfThickness, double freq, double amp, Color color) {
        if (halfThickness < 0.8) return;
        Path2D.Double ribbon = new Path2D.Double();
        double step = length / SAMPLE_POINTS;

        for (int i = 0; i <= SAMPLE_POINTS; i++) {
            double x = i * step;
            double ripple = Math.sin(x * freq - lifeTick * 0.45) * amp;
            double y = -halfThickness + ripple;
            if (i == 0) ribbon.moveTo(x, y);
            else ribbon.lineTo(x, y);
        }
        for (int i = SAMPLE_POINTS; i >= 0; i--) {
            double x = i * step;
            double ripple = Math.cos(x * freq - lifeTick * 0.52) * amp;
            double y = halfThickness + ripple;
            ribbon.lineTo(x, y);
        }
        ribbon.closePath();

        g2d.setColor(color);
        g2d.fill(ribbon);
    }

    @Override
    protected BufferedImage[] getAnimations() {
        return SpriteManager.getInstance().getRoricBeamAnimations();
    }

    @Override
    public Direction getKnockbackDirection() {
        return this.direction;
    }

    @Override
    public void reset() {
        super.reset();
        hasHitPlayer = false;
        lifeTick = 0;
        currentAngle = startAngle;
    }

    @Override
    public void hitBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset, Color color) {
        renderHitBox(g, xLevelOffset, yLevelOffset, color);
    }

    @Override
    public void attackBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset) {

    }
}