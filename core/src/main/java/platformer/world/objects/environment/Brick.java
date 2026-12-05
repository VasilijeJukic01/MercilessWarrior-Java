package platformer.world.objects.environment;

import platformer.engine.core.GameContext;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.world.BrickDestroyedEvent;
import platformer.engine.event.events.world.ObjectStatePersistedEvent;
import platformer.world.objects.GameObject;
import platformer.world.objects.ObjType;
import platformer.gameplay.projectiles.Projectile;

import java.awt.*;
import java.awt.image.BufferedImage;

import static platformer.shared.constants.Constants.*;

public class Brick extends GameObject {

    public Brick(ObjType objType, int xPos, int yPos) {
        super(objType, xPos, yPos - (int) (BRICK_HEI / 2.2));
        initHitBox(BRICK_HB_WID, BRICK_HB_HEI);
        super.xOffset = BRICK_OFFSET_X;
        super.yOffset = BRICK_OFFSET_Y;
        hitBox.y += yOffset;
    }

    @Override
    public boolean blocksHorizontalMovement() {
        return alive;
    }

    @Override
    public boolean isStandableSurface() {
        return alive && animIndex < 1;
    }

    @Override
    public void onProjectileHit(Projectile projectile, GameContext context) {
        if (animate) return;
        setAnimate(true);
        Logger.getInstance().notify("Player breaks brick.", Message.NOTIFICATION);
        EventBus.getInstance().publish(new BrickDestroyedEvent(this));
        EventBus.getInstance().publish(new ObjectStatePersistedEvent(this));
    }

    @Override
    public String getPersistenceKey(String levelId) {
        int tileX = (int) Math.round(hitBox.x / TILES_SIZE);
        int tileY = (int) Math.round(hitBox.y / TILES_SIZE);
        return "BRICK_" + levelId + "_" + tileX + "_" + tileY;
    }

    @Override
    public void update() {
        if (animate) updateAnimation();
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset, BufferedImage[] animations) {
        int x = (int) hitBox.x - xOffset - xLevelOffset;
        int y = (int) hitBox.y - yOffset - yLevelOffset + (int) (BRICK_HEI / 4.7);
        g.drawImage(animations[animIndex], x, y, BRICK_WID, BRICK_HEI, null);
        hitBoxRenderer(g, xLevelOffset, yLevelOffset, Color.MAGENTA);
    }

    @Override
    public void hitBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset, Color color) {
        renderHitBox(g, xLevelOffset, yLevelOffset, color);
    }

    @Override
    public void attackBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset) {

    }
}