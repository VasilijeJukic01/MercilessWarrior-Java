package platformer.world.gameObjects.objects.traps;

import platformer.gameplay.entities.player.Player;
import platformer.world.gameObjects.GameObject;
import platformer.world.gameObjects.ObjType;

import java.awt.*;
import java.awt.image.BufferedImage;

import static platformer.shared.constants.Constants.*;

public class SmashTrap extends GameObject {

    public SmashTrap(ObjType objType, int xPos, int yPos) {
        super(objType, xPos, yPos);
        generateHitBox();
    }

    private void generateHitBox() {
        super.animate = true;
        initHitBox(SMASH_TRAP_HB_WID, SMASH_TRAP_HB_HEI);
        hitBox.y -= (int) (8 * SCALE);
        super.xOffset = SMASH_TRAP_OFFSET_X;
        super.yOffset = SMASH_TRAP_OFFSET_Y;
    }

    @Override
    public boolean isHazard() {
        return true;
    }

    @Override
    public boolean emitsDynamicLightCutout() {
        return true;
    }

    @Override
    public boolean canDamageEnemies() {
        return animIndex >= 1 && animIndex <= 7;
    }

    @Override
    public void checkPlayerHazard(Player player) {
        if (animIndex >= 1 && animIndex <= 6 && hitBox.intersects(player.getHitBox())) {
            player.triggerHazardRespawn(30);
        }
    }

    @Override
    public void update() {
        if (animate) updateAnimation();
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset, BufferedImage[] animations) {
        int x = (int) hitBox.x - xOffset - xLevelOffset;
        int y = (int) hitBox.y - yOffset - yLevelOffset;
        g.drawImage(animations[animIndex], x, y, SMASH_TRAP_WID, SMASH_TRAP_HEI, null);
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