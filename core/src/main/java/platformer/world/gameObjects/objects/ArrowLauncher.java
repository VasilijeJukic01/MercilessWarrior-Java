package platformer.world.gameObjects.objects;

import platformer.engine.audio.Audio;
import platformer.engine.audio.types.Sound;
import platformer.engine.core.GameContext;
import platformer.gameplay.entities.Direction;
import platformer.gameplay.entities.player.Player;
import platformer.world.gameObjects.GameObject;
import platformer.world.gameObjects.ObjType;
import platformer.gameplay.projectiles.ProjectileFactory;
import platformer.engine.physics.CollisionDetector;

import java.awt.*;
import java.awt.image.BufferedImage;

import static platformer.shared.constants.Constants.*;

public class ArrowLauncher extends GameObject {

    private final int yTile;

    public ArrowLauncher(ObjType objType, int xPos, int yPos) {
        super(objType, xPos, yPos);
        this.yTile = yPos / TILES_SIZE;
        initHitBox(ARROW_TRAP_HB_SIZE, ARROW_TRAP_HB_SIZE);
        if (objType == ObjType.ARROW_TRAP_LEFT) hitBox.x -= ARROW_TRAP_OFFSET;
        else if (objType == ObjType.ARROW_TRAP_RIGHT) hitBox.x += ARROW_TRAP_OFFSET;
        hitBox.y += (int) (2 * SCALE);
    }

    @Override
    public void update(GameContext context, int[][] levelData) {
        Player player = context.getPlayer();
        if (player != null) {
            boolean ready = !animate;
            double playerTopTile = player.getHitBox().y / TILES_SIZE;
            double playerBottomTile = (player.getHitBox().y + player.getHitBox().height) / TILES_SIZE;

            if (yTile < playerTopTile || yTile > playerBottomTile) ready = false;
            int distance = (int) Math.abs(player.getHitBox().x - hitBox.x);
            boolean inFront = (objType == ObjType.ARROW_TRAP_LEFT) ? (hitBox.x > player.getHitBox().x) : (hitBox.x < player.getHitBox().x);
            if (distance > TILES_SIZE * 5 || !inFront) ready = false;
            if (!CollisionDetector.canLauncherSeeEntity(levelData, player.getHitBox(), hitBox, yTile)) ready = false;

            if (ready) setAnimate(true);
        }

        update();
        if (animIndex == 9 && animTick == 0) {
            Audio.getInstance().getAudioPlayer().playSound(Sound.ARROW);
            Direction direction = (objType == ObjType.ARROW_TRAP_RIGHT) ? Direction.LEFT : Direction.RIGHT;
            ProjectileFactory.createArrow(new Point((int) hitBox.x, (int) hitBox.y), direction);
        }
    }

    @Override
    public void update() {
        if (animate) updateAnimation();
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset, BufferedImage[] animations) {
        int fS = 1, fC = 0;
        int sideOffset = 32;
        if (objType == ObjType.ARROW_TRAP_RIGHT) {
            fS = -1;
            fC = ARROW_TRAP_WID;
            sideOffset = 34;
        }
        int x = (int) hitBox.x - xOffset - xLevelOffset + fC - (int) (sideOffset * SCALE);
        int y = (int) hitBox.y - yOffset - yLevelOffset + (int) (1 * SCALE);
        g.drawImage(animations[animIndex], x, y, fS * ARROW_TRAP_WID, ARROW_TRAP_HEI, null);
        hitBoxRenderer(g, xLevelOffset, yLevelOffset, Color.BLUE);
    }

    @Override
    public void hitBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset, Color color) {
        renderHitBox(g, xLevelOffset, yLevelOffset, color);
    }

    @Override
    public void attackBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset) {

    }
}