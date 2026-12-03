package platformer.world.gameObjects.objects.traps;

import platformer.engine.audio.Audio;
import platformer.engine.core.GameContext;
import platformer.engine.core.config.BalanceManager;
import platformer.gameplay.entities.Direction;
import platformer.gameplay.entities.player.Player;
import platformer.world.gameObjects.GameObject;
import platformer.world.gameObjects.ObjType;

import java.awt.*;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

import static platformer.shared.constants.Constants.*;

/**
 * Destructible emerald thorn snare planted by Roric's angled trap arrows.
 */
public class RoricTrap extends GameObject {

    private final Direction direction;
    private int health = BalanceManager.getInstance().getCombat().getRoricTrapHealth();
    private double pulsePhase = 0.0;

    public RoricTrap(int xPos, int yPos, Direction direction) {
        super(ObjType.RORIC_TRAP, xPos, yPos);
        this.direction = direction;
        initHitBox(RORIC_TRAP_HB_WID, RORIC_TRAP_HB_HEI);
        super.yOffset = (int) (35 * SCALE);
        hitBox.y += yOffset;
        super.animate = true;
    }

    @Override
    public boolean emitsDynamicLightCutout() {
        return true;
    }

    @Override
    public void checkPlayerHazard(Player player) {
        if (!animate && hitBox.intersects(player.getHitBox())) {
            player.changeHealth(-BalanceManager.getInstance().getCombat().getRoricTrapDamage(), this);
        }
    }

    @Override
    public void onPlayerAttack(Rectangle2D.Double attackBox, int flipSign, GameContext context) {
        hit(10);
    }

    @Override
    public void update() {
        pulsePhase += 0.06;
        if (animate) {
            updateAnimation();
            if (animIndex >= 6) {
                animIndex = 6;
                animate = false;
            }
        }
    }

    public void hit(int damage) {
        this.health -= damage;
        if (health <= 0) {
            this.alive = false;
            Audio.getInstance().getAudioPlayer().playSlashSound();
        }
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset, BufferedImage[] animations) {
        renderEmeraldGlow(g, xLevelOffset, yLevelOffset);

        int x = (int) hitBox.x - xOffset - xLevelOffset;
        int y = (int) hitBox.y - yOffset - yLevelOffset;
        int drawOffsetX = (int) (-70 * SCALE);
        int width = RORIC_TRAP_WID;
        if (direction == Direction.LEFT) {
            x += width;
            drawOffsetX = (int) (-58 * SCALE);
            width *= -1;
        }

        g.drawImage(animations[animIndex], x + drawOffsetX, y, width, RORIC_TRAP_HEI, null);
        hitBoxRenderer(g, xLevelOffset, yLevelOffset, Color.PINK);
    }

    private void renderEmeraldGlow(Graphics g, int xLevelOffset, int yLevelOffset) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        double pulse = 0.78 + 0.22 * Math.sin(pulsePhase);
        int cx = (int) (hitBox.getCenterX() - xLevelOffset);
        int cy = (int) (hitBox.getMaxY() - yLevelOffset - 4 * SCALE);
        int r = (int) (24 * SCALE * pulse);

        RadialGradientPaint glow = new RadialGradientPaint(
                new Point2D.Float(cx, cy), r,
                new float[]{0.0f, 0.55f, 1.0f},
                new Color[]{new Color(115, 255, 165, (int) (135 * pulse)), new Color(35, 200, 105, (int) (65 * pulse)), new Color(10, 90, 50, 0)}
        );
        g2d.setPaint(glow);
        g2d.fillOval(cx - r, cy - r / 2, r * 2, r);
        g2d.dispose();
    }

    @Override
    public void hitBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset, Color color) {
        renderHitBox(g, xLevelOffset, yLevelOffset, color);
    }

    @Override
    public void attackBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset) {

    }
}