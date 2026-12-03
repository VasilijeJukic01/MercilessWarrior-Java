package platformer.gameplay.spells.types;

import platformer.engine.animation.SpriteManager;
import platformer.engine.audio.Audio;
import platformer.engine.audio.types.Sound;
import platformer.engine.core.config.BalanceManager;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.effects.ScreenShakeEvent;
import platformer.gameplay.entities.player.Player;
import platformer.gameplay.spells.Spell;
import platformer.gameplay.spells.SpellType;

import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;

import static platformer.shared.constants.Constants.*;

/**
 * Vertical sky-splitting emerald plasma pillar summoned by Roric, clipped cleanly to the 2D arena floor.
 */
public class RoricSkyBeam extends Spell {

    private static final int TELEGRAPH_DURATION = 60;
    private static final int ACTIVE_DURATION = 130;
    private static final int SAMPLE_POINTS = 22;

    private final boolean isTargeted;
    private final double groundWorldY;
    private boolean hasHitPlayer = false;
    private boolean isTelegraphing = true;
    private int telegraphTimer = 0;
    private int activeTick = 0;

    public RoricSkyBeam(SpellType spellType, int xPos, int yPos, boolean isTargeted, double groundWorldY) {
        super(spellType, xPos, yPos, RORIC_BEAM_HEI, RORIC_BEAM_WID);
        this.isTargeted = isTargeted;
        this.groundWorldY = groundWorldY;
        int offset = isTargeted ? (int) (25 * SCALE) : 0;
        double beamHeight = Math.max(TILES_SIZE * 4.0, groundWorldY - yPos);
        initHitBox(width / 10.0 + offset, beamHeight);
    }

    @Override
    public void update(Player player) {
        if (!active) return;
        if (isTelegraphing) {
            telegraphTimer++;
            if (telegraphTimer >= TELEGRAPH_DURATION) {
                isTelegraphing = false;
                activeTick = 0;
                if (isTargeted) {
                    Audio.getInstance().getAudioPlayer().playSound(Sound.LIGHTNING_1);
                    EventBus.getInstance().publish(new ScreenShakeEvent(18, 11.0));
                }
                else EventBus.getInstance().publish(new ScreenShakeEvent(9, 5.5));
            }
            return;
        }

        activeTick++;
        if (!hasHitPlayer && activeTick >= 8 && activeTick <= 72) {
            if (hitBox.intersects(player.getHitBox())) {
                player.changeHealth(-BalanceManager.getInstance().getCombat().getRoricSkyBeamSpellDamage(), this);
                hasHitPlayer = true;
            }
        }
        if (activeTick >= ACTIVE_DURATION) active = false;
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (!isActive()) return;
        int groundScreenY = Math.max(TILES_SIZE, (int) Math.round(groundWorldY - yLevelOffset + scale(7)));
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2d.clipRect(0, 0, GAME_WIDTH, groundScreenY);
        double centerX = hitBox.getCenterX() - xLevelOffset;
        double beamWidth = hitBox.width;

        if (isTelegraphing) renderTelegraph(g2d, centerX, beamWidth, groundScreenY);
        else renderPlasmaPillar(g2d, centerX, beamWidth, groundScreenY);
        g2d.dispose();
        if (!isTelegraphing) {
            hitBoxRenderer(g, xLevelOffset, yLevelOffset, Color.CYAN);
        }
    }

    private void renderTelegraph(Graphics2D g2d, double centerX, double beamWidth, int groundScreenY) {
        float progress = (float) telegraphTimer / TELEGRAPH_DURATION;
        float pulse = (float) (0.55 + 0.45 * Math.sin(telegraphTimer * 0.35));

        int outerW = (int) Math.max(4, beamWidth * (1.25 - 0.35 * progress));
        int xLeft = (int) (centerX - outerW / 2.0);
        g2d.setColor(new Color(255, 55, 75, (int) ((55 + 75 * progress) * pulse)));
        g2d.fillRect(xLeft, 0, outerW, groundScreenY);

        double pinchHalf = (beamWidth * 0.5) * (1.0 - progress * 0.85);
        g2d.setColor(new Color(145, 255, 190, (int) (130 + 110 * progress)));
        g2d.setStroke(new BasicStroke(1.3f * SCALE));
        g2d.drawLine((int) (centerX - pinchHalf), 0, (int) (centerX - pinchHalf), groundScreenY);
        g2d.drawLine((int) (centerX + pinchHalf), 0, (int) (centerX + pinchHalf), groundScreenY);

        g2d.setColor(new Color(255, 235, 215, (int) (180 + 70 * progress)));
        int coreW = Math.max(2, (int) (2.0 * SCALE));
        g2d.fillRect((int) (centerX - coreW / 2.0), 0, coreW, groundScreenY);

        int stripH = Math.max(2, scale(3));
        g2d.setColor(new Color(255, 110, 110, (int) ((150 + 100 * progress) * pulse)));
        g2d.fillRect(xLeft, groundScreenY - stripH, outerW, stripH);
    }

    private void renderPlasmaPillar(Graphics2D g2d, double centerX, double beamWidth, int groundScreenY) {
        float envelope;
        if (activeTick < 10) envelope = activeTick / 10.0f;
        else if (activeTick > ACTIVE_DURATION - 35) envelope = Math.max(0.0f, (ACTIVE_DURATION - activeTick) / 35.0f);
        else envelope = 1.0f;

        if (envelope <= 0.02f) return;

        double pulse = 1.0 + 0.12 * Math.sin(activeTick * 0.45);
        double halfBase = (beamWidth * 0.55) * envelope * pulse;

        drawVerticalRibbon(g2d, centerX, halfBase * 1.85, groundScreenY, 0.035, 2.2 * SCALE, new Color(25, 215, 115, (int) (95 * envelope)));
        drawVerticalRibbon(g2d, centerX, halfBase * 1.10, groundScreenY, 0.060, 1.5 * SCALE, new Color(115, 255, 165, (int) (205 * envelope)));
        drawVerticalRibbon(g2d, centerX, halfBase * 0.50, groundScreenY, 0.085, 0.6 * SCALE, new Color(245, 255, 235, (int) (245 * envelope)));

        int crestR = Math.max(8, (int) ((isTargeted ? 38.0 : 26.0) * SCALE * envelope * pulse));
        RadialGradientPaint groundCrest = new RadialGradientPaint(
                new Point2D.Double(centerX, groundScreenY), crestR,
                new float[]{0.0f, 0.45f, 1.0f},
                new Color[]{new Color(250, 255, 235, (int) (240 * envelope)), new Color(75, 255, 155, (int) (175 * envelope)), new Color(15, 140, 75, 0)}
        );
        g2d.setPaint(groundCrest);
        g2d.fillArc((int) (centerX - crestR), groundScreenY - crestR, crestR * 2, crestR * 2, 0, 180);

        g2d.setStroke(new BasicStroke(1.4f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2d.setColor(new Color(210, 255, 225, (int) (170 * envelope)));
        for (int i = 0; i < 4; i++) {
            double side = (i % 2 == 0) ? -1.0 : 1.0;
            double sx = centerX + side * (halfBase * (1.2 + 0.35 * (i % 2)));
            double sy = groundScreenY - (((activeTick * 8.0 * SCALE) + i * (groundScreenY / 4.0)) % Math.max(1, groundScreenY));
            g2d.drawLine((int) sx, (int) sy, (int) sx, (int) (sy - 14 * SCALE));
        }
    }

    private void drawVerticalRibbon(Graphics2D g2d, double centerX, double halfWidth, int groundScreenY, double freq, double amp, Color color) {
        if (halfWidth < 0.8 || groundScreenY <= 0) return;
        Path2D.Double pillar = new Path2D.Double();
        double stepY = (double) groundScreenY / SAMPLE_POINTS;

        for (int i = 0; i <= SAMPLE_POINTS; i++) {
            double y = i * stepY;
            double ripple = Math.sin(y * freq - activeTick * 0.40) * amp;
            double x = centerX - halfWidth + ripple;
            if (i == 0) pillar.moveTo(x, y);
            else pillar.lineTo(x, y);
        }
        for (int i = SAMPLE_POINTS; i >= 0; i--) {
            double y = i * stepY;
            double ripple = Math.cos(y * freq - activeTick * 0.48) * amp;
            double x = centerX + halfWidth + ripple;
            pillar.lineTo(x, y);
        }
        pillar.closePath();

        g2d.setColor(color);
        g2d.fill(pillar);
    }

    @Override
    protected BufferedImage[] getAnimations() {
        return SpriteManager.getInstance().getSkyBeamAnimations();
    }

    @Override
    public void reset() {
        super.reset();
        hasHitPlayer = false;
        isTelegraphing = true;
        telegraphTimer = 0;
        activeTick = 0;
    }

    @Override
    public void hitBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset, Color color) {
        renderHitBox(g, xLevelOffset, yLevelOffset, color);
    }

    @Override
    public void attackBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset) {

    }
}