package platformer.world.gameObjects.objects;

import platformer.gameplay.entities.player.Player;
import platformer.world.gameObjects.GameObject;
import platformer.world.gameObjects.Interactable;
import platformer.world.gameObjects.ObjType;
import platformer.ui.buttons.UIButtonRenderer;

import java.awt.*;
import java.awt.image.BufferedImage;

import static platformer.shared.constants.Constants.*;

/**
 * Represents a harvestable herb object in the game.
 */
public class Herb extends GameObject implements Interactable {

    private boolean active;

    public Herb(ObjType objType, int xPos, int yPos) {
        super(objType, xPos, yPos);
        initHitBox(HERB_HB_WID, HERB_HB_HEI);
        super.xOffset = HERB_OFFSET_X;
        super.yOffset = HERB_OFFSET_Y;
    }

    @Override
    public void update() { }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset, BufferedImage[] animations) {
        int drawX = (int) (hitBox.x - xOffset - xLevelOffset);
        int drawY = (int) (hitBox.y - yOffset - yLevelOffset);

        g.drawImage(animations[0], drawX, drawY, HERB_WID, HERB_HEI, null);
        hitBoxRenderer(g, xLevelOffset, yLevelOffset, Color.GREEN);
    }

    public void setActive(boolean active) {
        this.active = active;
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
    public boolean emitsDynamicLightCutout() {
        return true;
    }

    @Override
    public String getInteractionPrompt() {
        return "Herb";
    }

    @Override
    public void renderInteractionUI(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (!active) return;
        int centerX = (int) (hitBox.getCenterX() - xLevelOffset);
        int promptY = (int) (hitBox.y - yLevelOffset - 4 * SCALE);
        UIButtonRenderer.drawInteractionPrompt(g, "HARVEST", centerX, promptY);
    }
}
