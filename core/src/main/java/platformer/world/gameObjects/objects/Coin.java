package platformer.world.gameObjects.objects;

import platformer.engine.animation.SpriteManager;
import platformer.world.gameObjects.GameObject;
import platformer.world.gameObjects.ObjType;
import platformer.world.gameObjects.RenderLayer;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

import static platformer.engine.physics.CollisionDetector.canMoveHere;
import static platformer.engine.physics.CollisionDetector.getYPosOnTheCeil;
import static platformer.shared.constants.Constants.*;

/**
 * Collectible runic currency token with procedural 3D horizontal rotation, metallic rim thickness, sweeping specular glint, and tier-colored runic aura.
 */
public class Coin extends GameObject {

    private final CoinType coinType;
    private double floatOffset;
    private final int maxFloatOffset;
    private int floatDir = 1;

    private double spinPhase;
    private double airSpeed, xSpeed;
    private boolean inAir = true;

    public Coin(CoinType coinType, int xPos, int yPos, double xSpeed, double ySpeed) {
        super(ObjType.COIN, xPos, yPos);
        this.coinType = coinType;
        this.xSpeed = xSpeed;
        this.airSpeed = ySpeed;
        this.maxFloatOffset = (int) (5 * SCALE);
        this.spinPhase = Math.random() * Math.PI * 2.0;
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
        spinPhase += inAir ? 0.095 : 0.042;
        if (spinPhase > Math.PI * 200.0) spinPhase -= Math.PI * 200.0;

        if (inAir) updatePhysics(levelData);
        else updateFloating();
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset, BufferedImage[] animations) {
        BufferedImage[][] coinAnims = SpriteManager.getInstance().getCoinAnimations();
        if (coinAnims == null) return;
        BufferedImage[] rowAnims = coinAnims[coinType.getAnimationRow()];
        if (rowAnims == null || rowAnims.length == 0 || rowAnims[0] == null) return;

        BufferedImage tex = rowAnims[0];
        double cx = hitBox.getCenterX() - xLevelOffset;
        double cy = hitBox.getCenterY() - yLevelOffset;

        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

        renderRunicAura(g2d, cx, cy);

        double cos = Math.cos(spinPhase);
        double sin = Math.sin(spinPhase);
        double absCos = Math.abs(cos);
        double faceSign = (cos >= 0) ? 1.0 : -1.0;

        double turnTilt = sin * faceSign;

        double drawSize = 12.0 * SCALE;
        double faceW = Math.max(0.75 * SCALE, drawSize * absCos);
        double maxRimThick = 1.75 * SCALE;

        double visibleOffset = turnTilt * (maxRimThick * 0.5);
        double frontCenterX = cx + visibleOffset;
        double backCenterX = cx - visibleOffset;

        int topY = (int) Math.round(cy - drawSize / 2.0);
        int h = (int) Math.round(drawSize);
        int ovalW = Math.max(2, (int) Math.round(faceW));

        int backOvalX = (int) Math.round(backCenterX - faceW / 2.0);
        int bandX = (int) Math.round(Math.min(frontCenterX, backCenterX));
        int bandW = Math.max(1, (int) Math.round(Math.abs(frontCenterX - backCenterX)));

        g2d.setColor(new Color(14, 18, 22, 240));
        g2d.fillOval(backOvalX - 1, topY - 1, ovalW + 2, h + 2);
        g2d.fillRect(bandX, topY - 1, bandW, h + 2);

        g2d.setColor(getRimShadowColor());
        g2d.fillOval(backOvalX, topY, ovalW, h);
        g2d.fillRect(bandX, topY, bandW, h);

        g2d.setColor(getRimHighlightColor());
        int sheenY = topY + (int) Math.round(h * 0.25);
        int sheenH = Math.max(2, (int) Math.round(h * 0.28));
        g2d.fillOval(backOvalX, sheenY, ovalW, sheenH);
        g2d.fillRect(bandX, sheenY, bandW, sheenH);

        if (absCos > 0.06) {
            AffineTransform oldTx = g2d.getTransform();
            g2d.translate(frontCenterX, cy);
            g2d.scale((faceW / drawSize) * faceSign, 1.0);
            g2d.drawImage(tex, (int) Math.round(-drawSize / 2.0), (int) Math.round(-drawSize / 2.0), h, h, null);
            g2d.setTransform(oldTx);
            if (turnTilt > 0.05) {
                int faceLeftX = (int) Math.round(frontCenterX - faceW / 2.0);
                int shadeAlpha = Math.min(110, (int) (turnTilt * 95));
                g2d.setColor(new Color(8, 12, 16, shadeAlpha));
                g2d.fillOval(faceLeftX, topY, ovalW, h);
            }
        }

        g2d.dispose();
        hitBoxRenderer(g, xLevelOffset, yLevelOffset, Color.ORANGE);
    }

    private void renderRunicAura(Graphics2D g2d, double cx, double cy) {
        Color auraCol = switch (coinType) {
            case BRONZE -> new Color(85, 210, 225, 70);
            case SILVER -> new Color(55, 245, 220, 95);
            case GOLD -> new Color(255, 140, 45, 115);
        };
        float pulse = (float) (0.85 + 0.15 * Math.sin(spinPhase * 2.0));
        int r = (int) Math.round(10.5 * SCALE * pulse);
        if (r <= 2) return;

        RadialGradientPaint paint = new RadialGradientPaint(
                new Point2D.Double(cx, cy), r,
                new float[]{0.0f, 1.0f},
                new Color[]{auraCol, new Color(auraCol.getRed(), auraCol.getGreen(), auraCol.getBlue(), 0)}
        );
        g2d.setPaint(paint);
        g2d.fillOval((int) Math.round(cx - r), (int) Math.round(cy - r), r * 2, r * 2);
    }

    private Color getRimShadowColor() {
        return switch (coinType) {
            case BRONZE -> new Color(36, 48, 54);
            case SILVER -> new Color(42, 62, 68);
            case GOLD -> new Color(98, 66, 22);
        };
    }

    private Color getRimHighlightColor() {
        return switch (coinType) {
            case BRONZE -> new Color(64, 82, 90);
            case SILVER -> new Color(78, 118, 124);
            case GOLD -> new Color(168, 124, 46);
        };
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