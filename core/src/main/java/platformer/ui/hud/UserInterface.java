package platformer.ui.hud;

import platformer.engine.animation.SpriteManager;
import platformer.engine.core.Framework;
import platformer.gameplay.entities.Cooldown;
import platformer.gameplay.entities.player.Player;
import platformer.shared.utils.ImageUtils;
import platformer.ui.buttons.UIButtonRenderer;
import platformer.vfx.TimeCycleManager;
import platformer.world.minimap.MinimapManager;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import static platformer.shared.constants.AnimConstants.*;
import static platformer.shared.constants.Constants.*;
import static platformer.shared.constants.FilePaths.*;
import static platformer.shared.constants.UI.*;

/**
 * Renders the player's procedural runic-slate HUD, including portrait slot, resource bars, day/night clock, coin and level readout, ability cooldowns, ultimate gauge, and radar minimap.
 */
public class UserInterface {

    private static final Color TRACK_BG = new Color(8, 14, 18, 230);
    private static final Color TRACK_BORDER = new Color(72, 98, 104, 185);
    private static final Color BAR_HIGHLIGHT = new Color(255, 255, 255, 45);
    private static final Color BAR_SHADOW = new Color(0, 0, 0, 95);
    private static final Color DRAIN_COLOR = new Color(245, 210, 145, 200);
    private static final Color PORTRAIT_BORDER = new Color(65, 205, 200);
    private static final Color PORTRAIT_VIGNETTE = new Color(8, 14, 18, 140);
    private static final Color COIN_TEXT_COLOR = new Color(248, 224, 145);
    private static final Color LEVEL_TEXT_COLOR = new Color(165, 238, 235);
    private static final Color HP_TEXT_COLOR = new Color(242, 236, 234, 230);
    private static final Color TEXT_SHADOW = new Color(8, 12, 14, 225);

    private final Player player;
    private final QuickUsePanel quickUsePanel;
    private final MinimapPanel minimapPanel;
    private final TimeCycleManager timeCycleManager;
    private boolean minimapVisible = true;
    private boolean isInterior = false;

    private BufferedImage portrait;
    private BufferedImage coinIcon;
    private BufferedImage[] timeCycleIcons;

    private RoundRectangle2D.Double portraitClip;
    private GradientPaint healthPaint;
    private GradientPaint staminaPaint;
    private GradientPaint expPaint;

    private final Font barValueFont = new Font("Arial", Font.BOLD, FONT_SMALL);
    private final Font metaFont = UIButtonRenderer.getFont(7.0f * SCALE);
    private final Font unknownLocFont = new Font("Arial", Font.ITALIC, FONT_MEDIUM);

    private int maxHealthWidth;
    private int maxStaminaWidth;
    private int maxExpWidth;
    private int healthWidth;
    private int delayedHealthWidth;
    private int staminaWidth;
    private int expWidth;

    private double healthRatio = 1.0;
    private double delayedHealthRatio = 1.0;
    private int displayCurrentHealth;
    private int displayMaxHealth;
    private int timeCycleIconIndex;

    private final List<AbilitySlot> abilities;

    public UserInterface(Player player, MinimapManager minimapManager, TimeCycleManager timeCycleManager) {
        this.player = player;
        this.timeCycleManager = timeCycleManager;
        this.abilities = new ArrayList<>();
        this.quickUsePanel = new QuickUsePanel(player);
        this.minimapPanel = new MinimapPanel(minimapManager, RADAR_X, RADAR_Y, RADAR_WID, RADAR_HEI);
        init();
    }

    private void init() {
        this.maxHealthWidth = (int) (HEALTH_WID * SCALE);
        this.maxStaminaWidth = (int) (STAMINA_WID * SCALE);
        this.maxExpWidth = (int) (EXP_WID * SCALE);
        this.healthWidth = maxHealthWidth;
        this.delayedHealthWidth = maxHealthWidth;
        this.staminaWidth = maxStaminaWidth;
        this.expWidth = 0;

        int pad = scale(2);
        this.portraitClip = new RoundRectangle2D.Double(PORT_X + pad, PORT_Y + pad, PORT_WID - pad * 2, PORT_HEI - pad * 2, scale(4), scale(4));
        this.healthPaint = new GradientPaint(HP_X, HP_Y, new Color(118, 20, 28), HP_X + maxHealthWidth, HP_Y, new Color(214, 52, 62));
        this.staminaPaint = new GradientPaint(ST_X, ST_Y, new Color(20, 58, 102), ST_X + maxStaminaWidth, ST_Y, new Color(64, 166, 224));
        this.expPaint = new GradientPaint(XP_X, XP_Y, new Color(20, 102, 86), XP_X + maxExpWidth, XP_Y, new Color(74, 232, 198));

        loadHUDAssets();
        loadAbilities();
        loadTimeCycleIcons();
    }

    private void loadHUDAssets() {
        int pad = scale(2);
        BufferedImage rawPortrait = ImageUtils.importImage(PLAYER_PORTRAIT, -1, -1);
        if (rawPortrait != null) {
            this.portrait = resizeSmooth(rawPortrait, PORT_WID - pad * 2, PORT_HEI - pad * 2);
        }
        BufferedImage[][] coins = SpriteManager.getInstance().getCoinAnimations();
        if (coins != null && coins.length > 1 && coins[1] != null && coins[1][0] != null) {
            int iconSize = Math.max(8, scale(9.5));
            this.coinIcon = resizeSmooth(coins[1][0], iconSize, iconSize);
        }
    }

    private void loadAbilities() {
        BufferedImage sheet = ImageUtils.importImage(PLAYER_ABILITY_SHEET, 180, 45);
        this.abilities.add(new AbilitySlot(sheet.getSubimage(0, 0, ABILITY_SLOT_W, ABILITY_SLOT_H), Cooldown.ATTACK, COOLDOWN_SLOT_X, COOLDOWN_SLOT_Y));
        this.abilities.add(new AbilitySlot(sheet.getSubimage(ABILITY_SLOT_W, 0, ABILITY_SLOT_W, ABILITY_SLOT_H), Cooldown.BLOCK, COOLDOWN_SLOT_X + COOLDOWN_SLOT_SPACING, COOLDOWN_SLOT_Y));
        this.abilities.add(new AbilitySlot(sheet.getSubimage(2 * ABILITY_SLOT_W, 0, ABILITY_SLOT_W, ABILITY_SLOT_H), Cooldown.DASH, COOLDOWN_SLOT_X + 2 * COOLDOWN_SLOT_SPACING, COOLDOWN_SLOT_Y));
        this.abilities.add(new AbilitySlot(sheet.getSubimage(3 * ABILITY_SLOT_W, 0, ABILITY_SLOT_W, ABILITY_SLOT_H), Cooldown.SPELL, COOLDOWN_SLOT_X + 3 * COOLDOWN_SLOT_SPACING, COOLDOWN_SLOT_Y));
    }

    private void loadTimeCycleIcons() {
        this.timeCycleIcons = new BufferedImage[4];
        BufferedImage sprite = ImageUtils.importImage(TIME_CYCLE_ICONS, -1, -1);
        if (sprite == null) return;
        int inset = scale(1.5);
        int iconW = Math.max(6, TIME_CYCLE_ICON_WID - inset * 2);
        int iconH = Math.max(6, TIME_CYCLE_ICON_HEI - inset * 2);
        for (int i = 0; i < 4; i++) {
            BufferedImage frame = sprite.getSubimage(i * TIME_CYCLE_W, 0, TIME_CYCLE_W, TIME_CYCLE_H);
            timeCycleIcons[i] = resizeSmooth(frame, iconW, iconH);
        }
    }

    private BufferedImage resizeSmooth(BufferedImage src, int targetW, int targetH) {
        int safeW = Math.max(1, targetW);
        int safeH = Math.max(1, targetH);
        BufferedImage current = src;
        int w = src.getWidth();
        int h = src.getHeight();
        while (w / 2 >= safeW && h / 2 >= safeH) {
            w /= 2;
            h /= 2;
            BufferedImage step = ImageUtils.createCompatibleImage(w, h);
            Graphics2D g2d = step.createGraphics();
            g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2d.drawImage(current, 0, 0, w, h, null);
            g2d.dispose();
            current = step;
        }
        BufferedImage out = ImageUtils.createCompatibleImage(safeW, safeH);
        Graphics2D g2d = out.createGraphics();
        g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2d.drawImage(current, 0, 0, safeW, safeH, null);
        g2d.dispose();
        return out;
    }

    private void updateBars(double currentHealth, double maxHealth, double currentStamina, double maxStamina, double currentExp, double expCap) {
        this.healthRatio = clampRatio(currentHealth, maxHealth);
        if (healthRatio >= delayedHealthRatio) {
            delayedHealthRatio = healthRatio;
        }
        else delayedHealthRatio = Math.max(healthRatio, delayedHealthRatio - 0.0035);

        double stRatio = clampRatio(currentStamina, maxStamina);
        double xpRatio = clampRatio(currentExp, expCap);

        this.displayCurrentHealth = (int) Math.ceil(Math.max(0.0, currentHealth));
        this.displayMaxHealth = (int) Math.round(Math.max(1.0, maxHealth));
        this.healthWidth = (int) Math.round(healthRatio * maxHealthWidth);
        this.delayedHealthWidth = (int) Math.round(delayedHealthRatio * maxHealthWidth);
        this.staminaWidth = (int) Math.round(stRatio * maxStaminaWidth);
        this.expWidth = (int) Math.round(xpRatio * maxExpWidth);
    }

    private double clampRatio(double value, double max) {
        if (max <= 0) return 0.0;
        return Math.max(0.0, Math.min(1.0, value / max));
    }

    private void updateTimeCycle() {
        if (timeCycleManager.isDawn()) timeCycleIconIndex = 0;
        else if (timeCycleManager.isDay()) timeCycleIconIndex = 1;
        else if (timeCycleManager.isDusk()) timeCycleIconIndex = 2;
        else timeCycleIconIndex = 3;
    }

    /**
     * Updates dynamic HUD bar fills, hit-drain smoothing, and day/night clock state.
     */
    public void update(double currentHealth, double maxHealth, double currentStamina, double maxStamina, double currentExp, double expCap) {
        updateBars(currentHealth, maxHealth, currentStamina, maxStamina, currentExp, expCap);
        updateTimeCycle();
    }

    /**
     * Renders the complete player HUD.
     */
    public void render(Graphics g) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        UIButtonRenderer.drawRunicSubPanel(g2d, HUD_X, HUD_Y, HUD_WID, HUD_HEI);
        renderPortrait(g2d);
        renderResourceBars(g2d);
        renderMetaStrip(g2d);
        g2d.dispose();

        if (!isInterior) {
            renderCooldown(g);
            quickUsePanel.render(g);
            if (!minimapVisible) renderUnknownLocation(g);
            else minimapPanel.render(g);
        }
    }

    private void renderPortrait(Graphics2D g2d) {
        UIButtonRenderer.drawRunicSlot(g2d, PORT_X, PORT_Y, PORT_WID, null, PORTRAIT_BORDER, false);
        if (portrait == null) return;

        int pad = scale(2);
        Shape oldClip = g2d.getClip();
        g2d.setClip(portraitClip);
        g2d.drawImage(portrait, PORT_X + pad, PORT_Y + pad, null);
        g2d.setClip(oldClip);

        g2d.setColor(PORTRAIT_VIGNETTE);
        g2d.setStroke(new BasicStroke(Math.max(1.2f, SCALE)));
        g2d.draw(portraitClip);
    }

    private void renderResourceBars(Graphics2D g2d) {
        boolean lowHealth = healthRatio > 0.0 && healthRatio <= 0.25;
        renderBar(g2d, HP_X, HP_Y, maxHealthWidth, HP_HEI, healthWidth, delayedHealthWidth, healthPaint, true, lowHealth);
        renderHealthLabel(g2d);

        renderBar(g2d, ST_X, ST_Y, maxStaminaWidth, ST_HEI, staminaWidth, 0, staminaPaint, true, false);
        renderBar(g2d, XP_X, XP_Y, maxExpWidth, XP_HEI, expWidth, 0, expPaint, false, false);
    }

    private void renderBar(Graphics2D g2d, int x, int y, int maxW, int height, int fillW, int trailW,
                           GradientPaint paint, boolean bevel, boolean lowAlert) {
        int arc = Math.min(scale(3), height);

        g2d.setColor(TRACK_BG);
        g2d.fillRoundRect(x, y, maxW, height, arc, arc);

        if (trailW > fillW && trailW > 0) {
            int trailArc = Math.min(arc, trailW);
            g2d.setColor(DRAIN_COLOR);
            g2d.fillRoundRect(x, y, trailW, height, trailArc, trailArc);
        }

        if (fillW > 0) {
            int fillArc = Math.min(arc, fillW);
            g2d.setPaint(paint);
            g2d.fillRoundRect(x, y, fillW, height, fillArc, fillArc);

            if (bevel && height >= 4) {
                g2d.setColor(BAR_HIGHLIGHT);
                g2d.fillRoundRect(x, y, fillW, Math.max(1, height / 3), fillArc, fillArc);
                g2d.setColor(BAR_SHADOW);
                g2d.fillRect(x, y + height - Math.max(1, height / 5), fillW, Math.max(1, height / 5));
            }
        }

        if (lowAlert) {
            float pulse = (float) (0.55 + 0.45 * Math.sin(System.currentTimeMillis() * 0.014));
            g2d.setColor(new Color(255, 75, 75, (int) (220 * pulse)));
            g2d.setStroke(new BasicStroke(Math.max(1.2f, 0.9f * SCALE)));
            g2d.drawRoundRect(x, y, maxW, height, arc, arc);
        }
        else {
            g2d.setColor(TRACK_BORDER);
            g2d.setStroke(new BasicStroke(1.0f));
            g2d.drawRoundRect(x, y, maxW, height, arc, arc);
        }
    }

    private void renderHealthLabel(Graphics2D g2d) {
        if (displayMaxHealth <= 0) return;
        String text = displayCurrentHealth + " / " + displayMaxHealth;
        g2d.setFont(barValueFont);
        FontMetrics fm = g2d.getFontMetrics();
        int capH = (int) (fm.getAscent() * 0.72f);
        int tx = HP_X + (maxHealthWidth - fm.stringWidth(text)) / 2;
        int ty = HP_Y + (HP_HEI + capH) / 2;

        g2d.setColor(TEXT_SHADOW);
        g2d.drawString(text, tx + 1, ty + 1);
        g2d.setColor(HP_TEXT_COLOR);
        g2d.drawString(text, tx, ty);
    }

    private void renderMetaStrip(Graphics2D g2d) {
        UIButtonRenderer.drawRunicSlot(g2d, TIME_CYCLE_ICON_X, TIME_CYCLE_ICON_Y, TIME_CYCLE_ICON_WID, null, null, false);
        if (timeCycleIcons != null && timeCycleIcons[timeCycleIconIndex] != null) {
            int inset = scale(1.5);
            g2d.drawImage(timeCycleIcons[timeCycleIconIndex], TIME_CYCLE_ICON_X + inset, TIME_CYCLE_ICON_Y + inset, null);
        }

        g2d.setFont(metaFont);
        FontMetrics fm = g2d.getFontMetrics();
        int capH = (int) (fm.getAscent() * 0.72f);
        int textY = TIME_CYCLE_ICON_Y + (TIME_CYCLE_ICON_HEI + capH) / 2;

        int coinX = TIME_CYCLE_ICON_X + TIME_CYCLE_ICON_WID + scale(6);
        if (coinIcon != null) {
            int iconY = TIME_CYCLE_ICON_Y + (TIME_CYCLE_ICON_HEI - coinIcon.getHeight()) / 2;
            g2d.drawImage(coinIcon, coinX, iconY, null);
            coinX += coinIcon.getWidth() + scale(3);
        }

        String coinText = String.valueOf(player.getCoins());
        g2d.setColor(TEXT_SHADOW);
        g2d.drawString(coinText, coinX + 1, textY + 1);
        g2d.setColor(COIN_TEXT_COLOR);
        g2d.drawString(coinText, coinX, textY);

        String lvlText = "LVL " + player.getLevel();
        int rightEdge = HP_X + maxHealthWidth;
        int lvlX = rightEdge - fm.stringWidth(lvlText);
        g2d.setColor(TEXT_SHADOW);
        g2d.drawString(lvlText, lvlX + 1, textY + 1);
        g2d.setColor(LEVEL_TEXT_COLOR);
        g2d.drawString(lvlText, lvlX, textY);
    }

    private void renderCooldown(Graphics g) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        int pad = scale(4);
        int barW = 3 * COOLDOWN_SLOT_SPACING + COOLDOWN_SLOT_SIZE + pad * 2;
        int barH = COOLDOWN_SLOT_SIZE + pad * 2;
        UIButtonRenderer.drawRunicSubPanel(g2d, COOLDOWN_SLOT_X - pad, COOLDOWN_SLOT_Y - pad, barW, barH);

        abilities.forEach(ability -> ability.render(g2d, player));
        renderUltimateGauge(g2d, COOLDOWN_SLOT_X - pad, COOLDOWN_SLOT_Y + COOLDOWN_SLOT_SIZE + pad + scale(4), barW);

        g2d.dispose();
    }

    private void renderUltimateGauge(Graphics2D g2d, int x, int y, int width) {
        if (player.getUltimateHandler() == null) return;

        double current = player.getUltimateHandler().getCurrentCharge();
        double max = Math.max(1.0, player.getUltimateHandler().getMaxCharge());
        double ratio = Math.min(1.0, current / max);
        boolean ready = player.getUltimateHandler().isReady();

        int height = scale(14);
        UIButtonRenderer.drawRunicSubPanel(g2d, x, y, width, height);

        int barInsetX = x + scale(18);
        int barInsetY = y + scale(3);
        int barMaxW = width - scale(22);
        int barH = height - scale(6);
        int fillW = (int) Math.round(barMaxW * ratio);

        g2d.setColor(new Color(8, 14, 18, 220));
        g2d.fillRoundRect(barInsetX, barInsetY, barMaxW, barH, scale(3), scale(3));

        if (fillW > 0) {
            Color cStart = ready ? new Color(255, 175, 25) : new Color(0, 155, 180);
            Color cEnd = ready ? new Color(255, 240, 110) : new Color(65, 245, 240);
            GradientPaint gp = new GradientPaint(barInsetX, barInsetY, cStart, barInsetX + fillW, barInsetY, cEnd);
            g2d.setPaint(gp);
            g2d.fillRoundRect(barInsetX, barInsetY, fillW, barH, scale(3), scale(3));
        }

        if (ready) {
            float pulse = (float) (0.65 + 0.35 * Math.sin(System.currentTimeMillis() * 0.012));
            g2d.setColor(new Color(255, 220, 75, (int) (185 * pulse)));
            g2d.setStroke(new BasicStroke(1.4f * SCALE));
            g2d.drawRoundRect(x - 1, y - 1, width + 2, height + 2, scale(6), scale(6));
        }

        int emblemCx = x + scale(9);
        int emblemCy = y + height / 2;
        int r = scale(4);
        Polygon diamond = new Polygon(
                new int[]{emblemCx, emblemCx + r, emblemCx, emblemCx - r},
                new int[]{emblemCy - r, emblemCy, emblemCy + r, emblemCy},
                4
        );
        g2d.setColor(ready ? new Color(255, 220, 75) : new Color(55, 225, 220));
        g2d.fillPolygon(diamond);

        String ultKey = Framework.getInstance().getKeyboardController().getKeyName("Ultimate").toUpperCase();
        String label = ready ? "ULTIMATE [" + ultKey + "]" : (int) Math.round(ratio * 100) + "%";
        g2d.setFont(UIButtonRenderer.getFont(6.5f * SCALE));
        FontMetrics fm = g2d.getFontMetrics();
        int tx = barInsetX + (barMaxW - fm.stringWidth(label)) / 2;
        int ty = barInsetY + (barH + (int) (fm.getAscent() * 0.72f)) / 2;

        g2d.setColor(new Color(8, 12, 14, 230));
        g2d.drawString(label, tx + 1, ty + 1);
        g2d.setColor(ready ? new Color(255, 250, 200) : new Color(215, 245, 245));
        g2d.drawString(label, tx, ty);
    }

    private void renderUnknownLocation(Graphics g) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        UIButtonRenderer.drawRunicSubPanel(g2d, RADAR_X, RADAR_Y, RADAR_WID, RADAR_HEI);
        g2d.setColor(new Color(175, 198, 202, 210));
        g2d.setFont(unknownLocFont);
        String text = "Unknown Location";
        FontMetrics fm = g2d.getFontMetrics();
        int textX = RADAR_X + (RADAR_WID - fm.stringWidth(text)) / 2;
        int textY = RADAR_Y + (RADAR_HEI - fm.getHeight()) / 2 + fm.getAscent();
        g2d.drawString(text, textX, textY);
        g2d.dispose();
    }

    public void setMinimapVisible(boolean visible) {
        this.minimapVisible = visible;
    }

    public void setInterior(boolean interior) {
        this.isInterior = interior;
    }
}