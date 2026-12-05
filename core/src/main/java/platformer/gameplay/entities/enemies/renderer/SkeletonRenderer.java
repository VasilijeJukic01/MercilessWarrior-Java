package platformer.gameplay.entities.enemies.renderer;

import platformer.engine.animation.SpriteManager;
import platformer.gameplay.entities.enemies.EnemyType;
import platformer.gameplay.entities.enemies.types.Skeleton;

import java.awt.*;
import java.awt.image.BufferedImage;

public class SkeletonRenderer implements EnemyRenderer<Skeleton> {

    private final BufferedImage[][] animations;

    public SkeletonRenderer() {
        this.animations = SpriteManager.getInstance().getEnemyAnimations(EnemyType.SKELETON);
    }

    @Override
    public void render(Graphics g, Skeleton s, int xLevelOffset, int yLevelOffset) {
        renderStandard(g, s, animations, xLevelOffset, yLevelOffset, Color.BLUE);
    }
}
