package platformer.world.gameObjects.objects;

import platformer.engine.audio.Audio;
import platformer.engine.core.GameContext;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.CrateDestroyedEvent;
import platformer.gameplay.entities.player.Player;
import platformer.world.gameObjects.GameObject;
import platformer.world.gameObjects.Interactable;
import platformer.world.gameObjects.ObjType;
import platformer.gameplay.inventory.item.InventoryItem;
import platformer.gameplay.projectiles.Projectile;
import platformer.ui.buttons.UIButtonRenderer;

import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import static platformer.shared.constants.Constants.*;

public class Container extends GameObject implements Interactable {

    private boolean active = false;
    private final List<InventoryItem> items = new ArrayList<>();

    public Container(ObjType objType, int xPos, int yPos) {
        super(objType, xPos, yPos);
        generateHitBox();
    }

    private void generateHitBox() {
        if (objType == ObjType.BOX) {
            initHitBox(BOX_HB_WID, BOX_HB_HEI);
            super.xOffset = BOX_OFFSET_X;
            super.yOffset = BOX_OFFSET_Y;
        }
        else if (objType == ObjType.BARREL) {
            initHitBox(BARREL_HB_WID, BARREL_HB_HEI);
            super.xOffset = BARREL_OFFSET_X;
            super.yOffset = BARREL_OFFSET_Y;
        }
        hitBox.y += yOffset + (int) (6 * SCALE);
        hitBox.x += xOffset / 2.0;
    }

    @Override
    public void configure(GameContext context) {
        if (items.isEmpty() && context.getObjectManager().getLootHandler() != null) {
            context.getObjectManager().getLootHandler().generateCrateLoot(this);
        }
    }

    @Override
    public boolean isStandableSurface() {
        return alive && animIndex < 1;
    }

    @Override
    public boolean canGlitchEntityInside() {
        return true;
    }

    @Override
    public boolean isAffectedByGravity() {
        return true;
    }

    @Override
    public boolean emitsDynamicLightCutout() {
        return true;
    }

    @Override
    public void onPlayerAttack(Rectangle2D.Double attackBox, int flipSign, GameContext context) {
        breakByPlayer();
    }

    @Override
    public void onPlayerFlame(Rectangle2D.Double flameBox, GameContext context) {
        breakByPlayer();
    }

    @Override
    public void onProjectileHit(Projectile projectile, GameContext context) {
        breakByPlayer();
    }

    @Override
    public void onEnemyAttack(Rectangle2D.Double attackBox, GameContext context) {
        if (animate) return;
        setAnimate(true);
        Audio.getInstance().getAudioPlayer().playCrateSound();
        Logger.getInstance().notify("Enemy breaks container.", Message.NOTIFICATION);
    }

    @Override
    public void onPlayerPush(Rectangle2D.Double playerBox, GameContext context) {
        if (animate) return;
        setAnimate(true);
        Audio.getInstance().getAudioPlayer().playCrateSound();
        Logger.getInstance().notify("Player was pushed into a container, breaking it.", Message.INFORMATION);
    }

    private void breakByPlayer() {
        if (animate) return;
        setAnimate(true);
        Audio.getInstance().getAudioPlayer().playCrateSound();
        Logger.getInstance().notify("Player breaks container.", Message.NOTIFICATION);
        EventBus.getInstance().publish(new CrateDestroyedEvent(this));
    }

    @Override
    public void update() {
        if (animate) updateAnimation();
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset, BufferedImage[] animations) {
        int x = (int) hitBox.x - xOffset - xLevelOffset;
        int y = (int) hitBox.y - yOffset - yLevelOffset;
        g.drawImage(animations[animIndex], x, y, CONTAINER_WID, CONTAINER_HEI, null);
        hitBoxRenderer(g, xLevelOffset, yLevelOffset, Color.ORANGE);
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
        this.active = true;
    }

    @Override
    public void onIntersect(Player player) {

    }

    @Override
    public void onExit(Player player) {
        this.active = false;
    }

    @Override
    public String getInteractionPrompt() {
        return "Container";
    }

    @Override
    public void renderInteractionUI(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (!active || !alive || animate) return;
        int centerX = (int) (hitBox.getCenterX() - xLevelOffset);
        int promptY = (int) (hitBox.y - yLevelOffset - 4 * SCALE);
        UIButtonRenderer.drawInteractionPrompt(g, "OPEN", centerX, promptY);
    }

    public List<InventoryItem> getItems() {
        return items;
    }
}