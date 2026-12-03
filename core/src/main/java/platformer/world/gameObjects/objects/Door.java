package platformer.world.gameObjects.objects;

import platformer.gameplay.entities.player.Player;
import platformer.world.gameObjects.GameObject;
import platformer.world.gameObjects.Interactable;
import platformer.world.gameObjects.ObjType;
import platformer.ui.buttons.UIButtonRenderer;

import java.awt.*;
import java.awt.image.BufferedImage;

import static platformer.shared.constants.Constants.SCALE;
import static platformer.shared.constants.Constants.TILES_SIZE;

public class Door extends GameObject implements Interactable {

    private boolean active;
    private String destination;

    public Door(ObjType objType, int xPos, int yPos, String destination) {
        super(objType, xPos, yPos);
        this.destination = destination;

        initHitBox(TILES_SIZE * 1.5, TILES_SIZE * 1.5);
        hitBox.y -= (TILES_SIZE * 0.5);
        hitBox.x += (7 * SCALE );
    }

    @Override
    public void update() {

    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset, BufferedImage[] animations) {
        hitBoxRenderer(g, xLevelOffset, yLevelOffset, Color.CYAN);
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
    public boolean requiresSpriteSheet() {
        return false;
    }

    @Override
    public String getInteractionPrompt() {
        return "Door:" + destination;
    }

    @Override
    public void renderInteractionUI(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (!active) return;
        int centerX = (int) (hitBox.getCenterX() - xLevelOffset);
        int promptY = (int) (hitBox.y - yLevelOffset - 8 * SCALE);
        UIButtonRenderer.drawInteractionPrompt(g, "ENTER", centerX, promptY);
    }

    public void setDestination(String destination) {
        this.destination = destination;
    }
}