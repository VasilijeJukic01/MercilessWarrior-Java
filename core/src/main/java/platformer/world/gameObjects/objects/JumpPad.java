package platformer.world.gameObjects.objects;

import platformer.engine.event.EventBus;
import platformer.engine.event.events.JumpPadLaunchedEvent;
import platformer.gameplay.entities.player.Player;
import platformer.world.gameObjects.GameObject;
import platformer.world.gameObjects.Interactable;
import platformer.world.gameObjects.ObjType;

import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;

import static platformer.shared.constants.Constants.*;

/**
 * Interactive kinetic launch pad that propels the player upward, renders local rising spores and launch plumes,
 * and publishes a {@link JumpPadLaunchedEvent} for decoupled world feedback.
 */
public class JumpPad extends GameObject implements Interactable {

    private boolean used = false;
    private final double launchSpeed = -6.0 * SCALE;

    private double pulsePhase = 0.0;
    private int launchFlashTicks = 0;
    private int launchCooldown = 0;

    public JumpPad(ObjType objType, int xPos, int yPos) {
        super(objType, xPos, yPos);
        initHitBox(JUMP_PAD_HB_WID, JUMP_PAD_HB_HEI);
        super.xOffset = JUMP_PAD_OFFSET_X;
        super.yOffset = JUMP_PAD_OFFSET_Y;
        hitBox.x += xOffset;
        hitBox.y += yOffset;
    }

    @Override
    public void update() {
        pulsePhase += 0.032;
        if (pulsePhase > Math.PI * 200.0) {
            pulsePhase -= Math.PI * 200.0;
        }
        if (launchFlashTicks > 0) {
            launchFlashTicks--;
        }
        if (launchCooldown > 0) {
            launchCooldown--;
        }

        if (used) {
            animTick++;
            if (animTick >= animSpeed) {
                animTick = 0;
                animIndex++;
                if (animIndex >= 20) {
                    animIndex = 0;
                    used = false;
                }
            }
        }
        else {
            animTick++;
            if (animTick >= animSpeed) {
                animTick = 0;
                animIndex++;
                if (animIndex >= 10) animIndex = 0;
            }
        }
    }

    /**
     * Propels the player upward and notifies the {@link EventBus} so feedback systems can trigger effects.
     */
    public void launchPlayer(Player player) {
        if (launchCooldown > 0) return;

        launchCooldown = 18;
        used = true;
        animIndex = 10;
        launchFlashTicks = 28;
        player.launch(launchSpeed);

        EventBus.getInstance().publish(new JumpPadLaunchedEvent(hitBox.getCenterX(), hitBox.y));
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset, BufferedImage[] animations) {
        int x = (int) hitBox.x - xOffset - xLevelOffset - (int) (15 * SCALE);
        int y = (int) hitBox.y - yOffset - yLevelOffset - (int) (5 * SCALE);
        g.drawImage(animations[animIndex], x, y, JUMP_PAD_WID, JUMP_PAD_HEI, null);
        renderKineticOverlay(g, xLevelOffset, yLevelOffset);
        hitBoxRenderer(g, xLevelOffset, yLevelOffset, Color.BLUE);
    }

    private void renderKineticOverlay(Graphics g, int xLevelOffset, int yLevelOffset) {
        double cx = hitBox.getCenterX() - xLevelOffset;
        double topY = hitBox.y - yLevelOffset;
        if (cx < -64 || cx > GAME_WIDTH + 64 || topY < -64 || topY > GAME_HEIGHT + 64) return;

        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        double padHalfW = hitBox.width * 0.48;

        for (int i = 0; i < 3; i++) {
            double cycle = ((pulsePhase * 0.32) + i * 0.333) % 1.0;
            double mx = cx + Math.sin(pulsePhase * 0.8 + i * 2.1) * (padHalfW * 0.72);
            double my = topY - cycle * (13.0 * SCALE);
            float env = (float) Math.sin(cycle * Math.PI);
            int ma = Math.max(0, Math.min(200, (int) (env * 175)));
            int s = Math.max(2, (int) (1.8 * SCALE));
            g2d.setColor(new Color(175, 252, 255, ma));
            g2d.fillRect((int) mx - s / 2, (int) my - s / 2, s, s);
        }

        if (launchFlashTicks > 0) {
            float life = launchFlashTicks / 28.0f;
            double plumeH = (34.0 + (1.0 - life) * 26.0) * SCALE;
            double plumeW = padHalfW * (0.55 + 0.45 * life);

            Path2D.Double plume = new Path2D.Double();
            plume.moveTo(cx - plumeW, topY);
            plume.lineTo(cx - plumeW * 0.35, topY - plumeH);
            plume.lineTo(cx + plumeW * 0.35, topY - plumeH);
            plume.lineTo(cx + plumeW, topY);
            plume.closePath();

            int outerA = Math.max(0, Math.min(200, (int) (life * 145)));
            int coreA = Math.max(0, Math.min(240, (int) (life * 210)));
            GradientPaint gp = new GradientPaint(
                    0f, (float) topY, new Color(95, 245, 255, outerA),
                    0f, (float) (topY - plumeH), new Color(220, 255, 255, 0)
            );
            g2d.setPaint(gp);
            g2d.fill(plume);

            g2d.setColor(new Color(240, 255, 255, coreA));
            g2d.setStroke(new BasicStroke((1.8f * life + 0.5f) * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2d.drawLine((int) cx, (int) topY, (int) cx, (int) (topY - plumeH * 0.85));
        }

        g2d.dispose();
    }

    @Override
    public void hitBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset, Color color) {
        renderHitBox(g, xLevelOffset, yLevelOffset, color);
    }

    @Override
    public void attackBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset) {

    }

    @Override
    public void onEnter(Player player) {
        launchPlayer(player);
    }

    @Override
    public void onIntersect(Player player) {
        if (launchCooldown == 0 && player.getAirSpeed() >= 0) {
            launchPlayer(player);
        }
    }

    @Override
    public void onExit(Player player) {

    }

    @Override
    public boolean emitsDynamicLightCutout() {
        return true;
    }

    @Override
    public String getInteractionPrompt() {
        return null;
    }
}