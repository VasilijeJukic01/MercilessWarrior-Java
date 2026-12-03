package platformer.gameplay.entities.enemies.renderer;

import platformer.engine.animation.SpriteManager;
import platformer.gameplay.entities.enemies.EnemyType;
import platformer.gameplay.entities.enemies.types.Ghoul;

import java.awt.*;
import java.awt.image.BufferedImage;

public class GhoulRenderer implements EnemyRenderer<Ghoul> {

    private final BufferedImage[][] animations;

    public GhoulRenderer() {
        this.animations = SpriteManager.getInstance().getEnemyAnimations(EnemyType.GHOUL);
    }

    @Override
    public void render(Graphics g, Ghoul gh, int xLevelOffset, int yLevelOffset) {
        renderStandard(g, gh, animations, xLevelOffset, yLevelOffset, Color.BLUE);
    }
}