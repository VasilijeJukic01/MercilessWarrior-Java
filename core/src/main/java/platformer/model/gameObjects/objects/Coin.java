package platformer.model.gameObjects.objects;

import platformer.animation.SpriteManager;
import platformer.model.gameObjects.GameObject;
import platformer.model.gameObjects.ObjType;
import platformer.model.gameObjects.RenderLayer;

import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

import static platformer.constants.Constants.*;
import static platformer.physics.CollisionDetector.canMoveHere;
import static platformer.physics.CollisionDetector.getYPosOnTheCeil;

public class Coin extends GameObject {

    private final CoinType coinType;
    private double floatOffset;
    private final int maxFloatOffset;
    private int floatDir = 1;

    private double airSpeed, xSpeed;
    private boolean inAir = true;

    public Coin(CoinType coinType, int xPos, int yPos, double xSpeed, double ySpeed) {
        super(ObjType.COIN, xPos, yPos);
        this.coinType = coinType;
        this.xSpeed = xSpeed;
        this.airSpeed = ySpeed;
        this.maxFloatOffset = (int) (5 * SCALE);
        generateHitBox();
    }

    private void generateHitBox() {
        super.animate = true;
        initHitBox(COIN_HB_SIZE, COIN_HB_SIZE);
        super.xOffset = COIN_OFFSET;
        super.yOffset = COIN_OFFSET;
    }

    @Override
    public RenderLayer getRenderLayer() {
        return RenderLayer.FOREGROUND_ENTITIES;
    }

    private void updateFloating() {
        floatOffset += (0.065 * SCALE * floatDir);
        if (floatOffset >= maxFloatOffset) floatDir = -1;
        else if (floatOffset < 0) floatDir = 1;
        hitBox.y = yPos + floatOffset;
    }

    private void updatePhysics(int[][] levelData) {
        airSpeed += COIN_GRAVITY;
        if (canMoveHere(hitBox.x, hitBox.y + airSpeed, hitBox.width, hitBox.height, levelData)) {
            hitBox.y += airSpeed;
        }
        else {
            if (airSpeed < 0) {
                hitBox.y = getYPosOnTheCeil(hitBox, airSpeed);
                airSpeed *= -0.4;
            }
            else {
                hitBox.y = getCoinYPos(hitBox);
                inAir = false;
                xSpeed = 0;
                yPos = (int) hitBox.y;
                airSpeed = 0;
            }
        }

        if (inAir) {
            if (canMoveHere(hitBox.x + xSpeed, hitBox.y, hitBox.width, hitBox.height, levelData)) {
                hitBox.x += xSpeed;
            }
            else xSpeed *= -0.4;
        }
    }

    private double getCoinYPos(Rectangle2D.Double hitBox) {
        int currentTile = (int) (hitBox.y / TILES_SIZE);
        return (currentTile + 1) * TILES_SIZE - hitBox.height - 1;
    }

    @Override
    public void update(int[][] levelData) {
        updateAnimation();
        if (inAir) updatePhysics(levelData);
        else updateFloating();
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset, BufferedImage[] animations) {
        BufferedImage[][] coinAnims = SpriteManager.getInstance().getCoinAnimations();
        BufferedImage[] rowAnims = (coinAnims != null) ? coinAnims[coinType.getAnimationRow()] : animations;
        if (rowAnims == null) return;

        int x = (int) hitBox.x - xOffset - xLevelOffset;
        int y = (int) hitBox.y - yOffset - yLevelOffset;
        g.drawImage(rowAnims[animIndex], x, y, COIN_WID, COIN_HEI, null);
        hitBoxRenderer(g, xLevelOffset, yLevelOffset, Color.ORANGE);
    }

    @Override
    public void update() {
    }

    @Override
    public void hitBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset, Color color) {
        renderHitBox(g, xLevelOffset, yLevelOffset, color);
    }

    @Override
    public void attackBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset) {

    }

    public int getValue() {
        return coinType.getValue();
    }

    public CoinType getCoinType() {
        return coinType;
    }
}