package platformer.gameplay.projectiles.types;

import platformer.engine.animation.SpriteManager;
import platformer.gameplay.entities.Direction;
import platformer.gameplay.projectiles.PRType;
import platformer.gameplay.projectiles.Projectile;

import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

import static platformer.shared.constants.Constants.*;

public class Arrow extends Projectile {

    private final BufferedImage image;

    public Arrow(int xPos, int yPos, Direction direction) {
        super(PRType.ARROW, direction);
        this.image = SpriteManager.getInstance().getArrowImage();
        initHitBox(xPos, yPos);
    }

    private void initHitBox(int xPos, int yPos) {
        int xOffset = (direction == Direction.RIGHT) ? ARROW_OFFSET_X_RIGHT : ARROW_OFFSET_X_LEFT;
        super.hitBox = new Rectangle2D.Double(xPos+xOffset, yPos+ARROW_OFFSET_Y, ARROW_WID, ARROW_HEI);
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        int fS = 1, fC = 0;
        if (direction == Direction.LEFT) {
            fS = -1;
            fC = (int) (32 * SCALE);
        }
        int x = (int)hitBox.x - xLevelOffset + fC;
        int y = (int)hitBox.y - yLevelOffset;
        g.drawImage(image, x, y, fS * ARROW_WID, ARROW_HEI, null);
        renderHitBox(g, xLevelOffset, yLevelOffset, Color.BLUE);
    }

    @Override
    public Shape getShapeBounds() {
        return super.hitBox;
    }
}
