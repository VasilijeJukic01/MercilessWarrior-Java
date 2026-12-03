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
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.Random;

import static platformer.shared.constants.Constants.*;

/**
 * Area-denial barrage of emerald spirit arrows and erupting briars summoned by Roric.
 */
public class ArrowRain extends Spell {

    private static final int DAMAGE_COOLDOWN = 20;
    private static final int STREAK_COUNT = 14;

    private int flurryTick = 0;
    private int currentDamageCooldown = 0;
    private boolean shakeTriggered = false;

    private final double[] streakX = new double[STREAK_COUNT];
    private final double[] streakY = new double[STREAK_COUNT];
    private final double[] streakSpeed = new double[STREAK_COUNT];
    private final double[] streakLen = new double[STREAK_COUNT];
    private final Random rand = new Random();

    public ArrowRain(SpellType spellType, int xPos, int yPos) {
        super(spellType, xPos, yPos, RORIC_RAIN_WID, RORIC_RAIN_HEI);
        initHitBox();
        initStreaks();
    }

    private void initHitBox() {
        super.hitBox = new Rectangle2D.Double(xPos + RORIC_BEAM_OFFSET_X, yPos + RORIC_BEAM_OFFSET_Y, RORIC_RAIN_HB_WID, RORIC_RAIN_HEI);
    }

    private void initStreaks() {
        for (int i = 0; i < STREAK_COUNT; i++) {
            resetStreak(i, true);
        }
    }

    private void resetStreak(int i, boolean randomY) {
        streakX[i] = hitBox.x + rand.nextDouble() * hitBox.width;
        streakY[i] = randomY ? (hitBox.y + rand.nextDouble() * hitBox.height) : hitBox.y;
        streakSpeed[i] = (6.5 + rand.nextDouble() * 4.5) * SCALE;
        streakLen[i] = (24.0 + rand.nextDouble() * 18.0) * SCALE;
    }

    @Override
    public void update(Player player) {
        if (!active) return;
        if (!shakeTriggered) {
            shakeTriggered = true;
            EventBus.getInstance().publish(new ScreenShakeEvent(12, 5.5));
        }

        flurryTick++;
        if (flurryTick <= 36 && flurryTick % 7 == 1) {
            Sound shot = (flurryTick % 2 == 0) ? Sound.RORIC_ARROW_SHOOT_1 : Sound.RORIC_ARROW_SHOOT_2;
            Audio.getInstance().getAudioPlayer().playSound(shot);
        }

        if (currentDamageCooldown > 0) currentDamageCooldown--;
        if (currentDamageCooldown == 0 && hitBox.intersects(player.getHitBox())) {
            player.changeHealth(-BalanceManager.getInstance().getCombat().getArrowRainSpellDamage(), this);
            currentDamageCooldown = DAMAGE_COOLDOWN;
        }

        for (int i = 0; i < STREAK_COUNT; i++) {
            streakY[i] += streakSpeed[i];
            if (streakY[i] > hitBox.getMaxY() - scale(14)) {
                resetStreak(i, false);
            }
        }

        updateAnimation();
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (!isActive()) return;

        int x = (int) hitBox.x - xLevelOffset - (int) (135 * SCALE);
        int y = (int) hitBox.y - yLevelOffset;
        g.drawImage(getAnimations()[getAnimIndex()], x, y, getWidth(), getHeight(), null);
        renderEmeraldArrowStreaks(g, xLevelOffset, yLevelOffset);
        hitBoxRenderer(g, xLevelOffset, yLevelOffset, Color.CYAN);
    }

    private void renderEmeraldArrowStreaks(Graphics g, int xLevelOffset, int yLevelOffset) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        float fade = (animIndex >= 10) ? Math.max(0.0f, (13 - animIndex) / 3.0f) : 1.0f;
        int outerAlpha = Math.max(0, Math.min(255, (int) (155 * fade)));
        int coreAlpha = Math.max(0, Math.min(255, (int) (235 * fade)));

        Stroke outerStroke = new BasicStroke(2.8f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
        Stroke innerStroke = new BasicStroke(1.2f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
        for (int i = 0; i < STREAK_COUNT; i++) {
            int sx = (int) (streakX[i] - xLevelOffset), sy = (int) (streakY[i] - yLevelOffset);
            int topY = (int) (sy - streakLen[i]);
            g2d.setStroke(outerStroke);
            g2d.setColor(new Color(70, 255, 160, outerAlpha));
            g2d.drawLine(sx, topY, sx, sy);
            g2d.setStroke(innerStroke);
            g2d.setColor(new Color(240, 255, 225, coreAlpha));
            g2d.drawLine(sx, topY + (int) (4 * SCALE), sx, sy);
        }

        g2d.dispose();
    }

    @Override
    protected BufferedImage[] getAnimations() {
        return SpriteManager.getInstance().getArrowRainAnimations();
    }

    @Override
    public void reset() {
        super.reset();
        currentDamageCooldown = 0;
        shakeTriggered = false;
    }

    @Override
    public void hitBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset, Color color) {
        renderHitBox(g, xLevelOffset, yLevelOffset, color);
    }

    @Override
    public void attackBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset) {

    }
}