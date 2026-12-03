package platformer.world.gameObjects.npc;

import platformer.engine.animation.SpriteManager;
import platformer.engine.core.GameContext;
import platformer.gameplay.entities.Direction;
import platformer.gameplay.entities.player.Player;
import platformer.world.gameObjects.GameObject;
import platformer.world.gameObjects.Interactable;
import platformer.world.gameObjects.ObjType;
import platformer.world.gameObjects.RenderLayer;
import platformer.engine.physics.CollisionDetector;
import platformer.ui.buttons.UIButtonRenderer;

import java.awt.*;
import java.awt.image.BufferedImage;

import static platformer.shared.constants.Constants.SCALE;
import static platformer.shared.constants.Constants.TILES_SIZE;

public class Npc extends GameObject implements Interactable {

    private boolean active = false;
    private final NpcType npcType;
    private int progression = 1;
    private int dialogueIndicator = 0;
    private Direction direction = Direction.RIGHT;

    private static final double TURN_DEAD_ZONE_FACTOR = 0.3;

    public Npc(ObjType objType, int xPos, int yPos, NpcType npcType) {
        super(objType, xPos - (int) (25 * SCALE), yPos + npcType.getHei() - TILES_SIZE);
        configureAnimSpeed();
        this.npcType = npcType;
        generateHitBox();
    }

    private void generateHitBox() {
        super.animate = true;
        initHitBox(npcType.getHitboxWidth(), npcType.getHitboxHeight());
        configureHitboxOffsets();
        super.xOffset = npcType.getXOffset();
        super.yOffset = npcType.getYOffset();
    }

    private void configureAnimSpeed() {
        if (npcType == NpcType.RORIC || npcType == NpcType.BLACKSMITH || npcType == NpcType.DOG || npcType == NpcType.SIR_DEJANOVIC) {
            super.animSpeed = 20;
        }
        else super.animSpeed = 34;
    }

    private void configureHitboxOffsets() {
        if (npcType == NpcType.RORIC) {
            hitBox.y -= (int) (100 * SCALE);
        }
        else if (npcType == NpcType.BLACKSMITH) {
            this.direction = Direction.LEFT;
            hitBox.x = xPos + (int) (25 * SCALE) + (int) (18 * SCALE);
            hitBox.y = yPos - npcType.getHei() + TILES_SIZE;
        }
        else if (npcType == NpcType.DOG) {
            this.direction = Direction.LEFT;
            hitBox.x = xPos + (int) (25 * SCALE) + (int) (11 * SCALE);
            hitBox.y = yPos - npcType.getHei() + TILES_SIZE;
        }
        else if (npcType == NpcType.SIR_DEJANOVIC) {
            this.direction = Direction.LEFT;
            hitBox.x = xPos + (int) (25 * SCALE);
            hitBox.y = yPos - npcType.getHei() + TILES_SIZE;
        }
    }

    @Override
    public void configure(GameContext context) {
        if (npcType == NpcType.BLACKSMITH || npcType == NpcType.SIR_DEJANOVIC) {
            int[][] lvlData = context.getLevelManager().getCurrentLevel().getLvlData();
            double groundY = CollisionDetector.getGroundY(hitBox.getCenterX(), hitBox.y, lvlData);
            hitBox.y = groundY - hitBox.height + (int) (2 * SCALE);
        }
    }

    @Override
    public RenderLayer getRenderLayer() {
        return RenderLayer.FOREGROUND_ENTITIES;
    }

    @Override
    public boolean requiresSpriteSheet() {
        return false;
    }

    @Override
    public boolean emitsDynamicLightCutout() {
        return true;
    }

    @Override
    protected void updateAnimation() {
        animTick++;
        if (animTick >= animSpeed) {
            animTick = 0;
            animIndex++;
            if (animIndex >= npcType.getSprites()) animIndex = 0;
        }
    }

    @Override
    public void update() {
        if (animate) updateAnimation();
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset, BufferedImage[] animations) {
        BufferedImage[] npcAnims = SpriteManager.getInstance().getNpcAnimations(npcType);
        if (npcAnims == null || animIndex >= npcAnims.length) return;

        int x = (int) hitBox.x - xOffset - xLevelOffset, y = (int) hitBox.y - yOffset - yLevelOffset;
        BufferedImage image = npcAnims[animIndex];

        if (direction == Direction.RIGHT) {
            int hitBoxCenterX = (int) (hitBox.x + hitBox.width / 2);
            x = hitBoxCenterX - (npcType.getWid() / 2) - xLevelOffset;
            if (npcType == NpcType.KRYSANTHE) x += (int) (20 * SCALE);
            g.drawImage(image, x + npcType.getWid(), y, -npcType.getWid(), npcType.getHei(), null);
        }
        else g.drawImage(image, x, y, npcType.getWid(), npcType.getHei(), null);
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
        double playerCenterX = player.getHitBox().getCenterX();
        double npcCenterX = getHitBox().getCenterX();

        double deadZoneWidth = getHitBox().width * TURN_DEAD_ZONE_FACTOR;
        double leftTurnThreshold = npcCenterX - (deadZoneWidth / 2);
        double rightTurnThreshold = npcCenterX + (deadZoneWidth / 2);

        if (playerCenterX < leftTurnThreshold) {
            setDirection(Direction.RIGHT);
        }
        else if (playerCenterX > rightTurnThreshold) {
            setDirection(Direction.LEFT);
        }
    }

    @Override
    public void onExit(Player player) {
        this.active = false;
    }

    @Override
    public String getInteractionPrompt() {
        String[] parts = getNpcType().name().split("_");
        StringBuilder pascalCaseName = new StringBuilder();
        for (String part : parts) {
            pascalCaseName.append(part.substring(0, 1).toUpperCase())
                    .append(part.substring(1).toLowerCase());
        }
        return "Npc" + pascalCaseName;
    }

    @Override
    public void renderInteractionUI(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (!active || !alive) return;
        int centerX = (int) (hitBox.getCenterX() - xLevelOffset);
        int promptY = (int) (hitBox.y - yLevelOffset - 10 * SCALE);
        String label = switch (npcType) {
            case BLACKSMITH -> "UPGRADE";
            case DOG -> "PET";
            default -> "TALK";
        };
        UIButtonRenderer.drawInteractionPrompt(g, label, centerX, promptY);
    }

    public DialogueBehavior getDialogueBehavior() {
        return npcType.getDialogueBehavior();
    }

    public int getDialogueIndicator() {
        return dialogueIndicator;
    }

    public void progress() {
        this.progression++;
    }

    public void increaseDialogueIndicator() {
        if (dialogueIndicator + 1 > progression) return;
        this.dialogueIndicator++;
    }

    public void setDirection(Direction direction) {
        this.direction = direction;
    }

    public NpcType getNpcType() {
        return npcType;
    }
}