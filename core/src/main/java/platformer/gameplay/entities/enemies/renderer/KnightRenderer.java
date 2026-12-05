package platformer.gameplay.entities.enemies.renderer;

import platformer.engine.animation.SpriteManager;
import platformer.gameplay.entities.enemies.EnemyType;
import platformer.gameplay.entities.enemies.types.Knight;

import java.awt.*;
import java.awt.image.BufferedImage;

public class KnightRenderer implements EnemyRenderer<Knight> {

    private final BufferedImage[][] animations;

    public KnightRenderer() {
        this.animations = SpriteManager.getInstance().getEnemyAnimations(EnemyType.KNIGHT);
    }

    @Override
    public void render(Graphics g, Knight k, int xLevelOffset, int yLevelOffset) {
        renderStandard(g, k, animations, xLevelOffset, yLevelOffset, Color.BLUE);
    }
}