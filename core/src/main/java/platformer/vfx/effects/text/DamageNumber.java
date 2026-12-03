package platformer.vfx.effects.text;

import platformer.ui.buttons.UIButtonRenderer;

import java.awt.*;
import java.awt.geom.AffineTransform;

import static platformer.shared.constants.Constants.*;

/**
 * Represents a stylized floating combat number or callout with a pop-in scale spring and dark outline.
 */
public class DamageNumber {

    private static final int POP_TICKS = 10;

    private final double baseX, baseY;
    private final String text;
    private final Color color;
    private final boolean emphasized;

    private double offsetX = 0.0;
    private double offsetY = 0.0;
    private final double vx;
    private double vy;
    private int age = 0;
    private float alpha = 1.0f;
    private boolean active = true;

    public DamageNumber(String text, double x, double y, Color color) {
        this.text = text;
        this.baseX = x;
        this.baseY = y;
        this.color = color;
        this.emphasized = text != null && text.contains("!");
        this.vx = (Math.random() - 0.5) * 0.35 * SCALE;
        this.vy = -(emphasized ? 0.95 : 0.72) * SCALE;
    }

    public void update() {
        if (!active) return;
        age++;
        offsetX += vx;
        offsetY += vy;
        vy *= 0.94;
        if (vy > -0.18 * SCALE) {
            vy = -0.18 * SCALE;
        }

        if (age > 16) {
            alpha -= DAMAGE_TEXT_FADE_SPEED;
            if (alpha <= 0) {
                alpha = 0;
                active = false;
            }
        }
    }

    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (!active) return;

        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0.0f, Math.min(1.0f, alpha))));

        float fontSize = emphasized ? (FONT_DAMAGE * 1.18f) : FONT_DAMAGE;
        g2d.setFont(UIButtonRenderer.getFont(fontSize));
        FontMetrics fm = g2d.getFontMetrics();
        int textWidth = fm.stringWidth(text);

        double popScale = 1.0;
        if (age < POP_TICKS) {
            double t = (double) age / POP_TICKS;
            double peak = emphasized ? 1.50 : 1.32;
            popScale = peak - (peak - 1.0) * (1.0 - Math.pow(1.0 - t, 3));
        }

        double cx = baseX + offsetX - xLevelOffset;
        double cy = baseY + offsetY - yLevelOffset;

        AffineTransform old = g2d.getTransform();
        g2d.translate(cx, cy);
        g2d.scale(popScale, popScale);

        int drawX = -textWidth / 2;
        int drawY = 0;
        int outline = Math.max(1, (int) Math.round(SCALE * 0.65));

        g2d.setColor(new Color(8, 10, 14, 235));
        g2d.drawString(text, drawX - outline, drawY);
        g2d.drawString(text, drawX + outline, drawY);
        g2d.drawString(text, drawX, drawY - outline);
        g2d.drawString(text, drawX, drawY + outline);
        g2d.drawString(text, drawX + outline, drawY + outline);

        g2d.setColor(color);
        g2d.drawString(text, drawX, drawY);

        g2d.setTransform(old);
        g2d.dispose();
    }

    public boolean isActive() {
        return active;
    }
}