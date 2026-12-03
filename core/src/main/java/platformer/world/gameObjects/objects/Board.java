package platformer.world.gameObjects.objects;

import platformer.gameplay.entities.player.Player;
import platformer.world.gameObjects.GameObject;
import platformer.world.gameObjects.Interactable;
import platformer.world.gameObjects.ObjType;
import platformer.ui.buttons.UIButtonRenderer;

import java.awt.*;
import java.awt.image.BufferedImage;

import static platformer.shared.constants.Constants.*;

public class Board extends GameObject implements Interactable {

    private boolean active;
    private String dialogueKey = "Board";
    private String promptLabel = "READ";
    private boolean invisible = false;

    public Board(ObjType objType, int xPos, int yPos) {
        super(objType, xPos, yPos);
        generateHitBox();
    }

    private void generateHitBox() {
        super.animate = true;
        initHitBox(BOARD_HB_WID, BOARD_HB_HEI);
        super.xOffset = BOARD_OFFSET_X;
        super.yOffset = BOARD_OFFSET_Y;
    }

    // Core
    @Override
    public void update() {
        if (animate) updateAnimation();
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset, BufferedImage[] animations) {
        if (!invisible) {
            int x = (int) hitBox.x - xOffset - xLevelOffset;
            int y = (int) hitBox.y - yOffset - yLevelOffset;
            g.drawImage(animations[animIndex], x, y, BOARD_WID, BOARD_HEI, null);
        }
        hitBoxRenderer(g, xLevelOffset, yLevelOffset, Color.MAGENTA);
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
        return dialogueKey;
    }

    @Override
    public void renderInteractionUI(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (!active) return;
        int centerX = (int) (hitBox.getCenterX() - xLevelOffset);
        int promptY = (int) (hitBox.y - yLevelOffset - 6 * SCALE);
        UIButtonRenderer.drawInteractionPrompt(g, promptLabel, centerX, promptY);
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public void setDialogueKey(String dialogueKey) {
        this.dialogueKey = dialogueKey;
    }

    public void setPromptLabel(String promptLabel) {
        this.promptLabel = promptLabel;
    }

    public void setInvisible(boolean invisible) {
        this.invisible = invisible;
    }
}