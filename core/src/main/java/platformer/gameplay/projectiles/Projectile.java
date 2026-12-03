package platformer.gameplay.projectiles;

import platformer.engine.core.GameContext;
import platformer.engine.core.config.BalanceManager;
import platformer.platform.debug.DebugSettings;
import platformer.gameplay.entities.Direction;
import platformer.gameplay.entities.player.Player;
import platformer.world.gameObjects.ObjectManager;
import platformer.engine.physics.CollisionDetector;
import platformer.engine.physics.DamageSource;

import java.awt.*;
import java.awt.geom.Rectangle2D;

import static platformer.shared.constants.Constants.ARROW_SPEED;
import static platformer.shared.constants.Constants.FIREBALL_SPEED;

/**
 * Base class for all projectiles in the game.
 */
public abstract class Projectile implements DamageSource {

    protected final PRType prType;
    protected Rectangle2D.Double hitBox;
    protected final Direction direction;
    protected boolean alive = true;
    protected boolean animate;
    private final int animSpeed = 20;
    protected int animTick, animIndex;

    public Projectile(PRType prType, Direction direction) {
        this.direction = direction;
        this.prType = prType;
    }

    protected Projectile(Direction direction) {
        this(null, direction);
    }

    protected void updateAnimation() {
        if (prType == null) return;
        animTick++;
        if (animTick >= animSpeed) {
            animTick = 0;
            animIndex++;
            if (animIndex >= prType.getSprites()) {
                animIndex = 0;
            }
        }
    }

    /**
     * Advances the projectile by one engine tick. Subclasses override this for custom trajectories or physics.
     */
    public void update(Player player, ObjectManager objectManager, int[][] levelData) {
        double xDir = 0, yDir = 0;
        if (direction != null) {
            switch (direction) {
                case LEFT -> { xDir = 1; yDir = 0; }
                case RIGHT -> { xDir = -1; yDir = 0; }
                case UP -> { xDir = 0; yDir = -1; }
                case DOWN -> { xDir = 0; yDir = 1; }
                case DEGREE_60 -> { xDir = 0.5; yDir = 1; }
                case DEGREE_45 -> { xDir = 1; yDir = 1; }
                case DEGREE_30 -> { xDir = 1.6; yDir = 1; }
                case N_DEGREE_45 -> { xDir = -1; yDir = 1; }
                case N_DEGREE_30 -> { xDir = -1.6; yDir = 1; }
                case N_DEGREE_60 -> { xDir = -0.5; yDir = 1; }
                default -> {}
            }
        }

        double speed = (prType == PRType.ARROW) ? ARROW_SPEED : FIREBALL_SPEED;
        hitBox.x += xDir * speed;
        hitBox.y += yDir * speed;

        if (animate) updateAnimation();
    }

    /**
     * Checks whether this projectile has collided with solid level geometry.
     */
    public boolean hasHitLevel(int[][] lvlData) {
        Rectangle bounds = getShapeBounds().getBounds();
        return CollisionDetector.isSolid(bounds.x + bounds.width, bounds.y + bounds.height, lvlData);
    }

    /**
     * Resolves contact with the player. Override for special pickups, dash-through rules, or custom effects.
     */
    public void onPlayerHit(Player player, GameContext context) {
        player.changeHealth(-getPlayerDamage(), this);
        this.alive = false;
    }

    public double getPlayerDamage() {
        return BalanceManager.getInstance().getCombat().getEnemyProjectileToPlayerDamage();
    }

    public boolean isHarmful() {
        return true;
    }

    public boolean isPlayerProjectile() {
        return false;
    }

    public boolean canHitPlayer() {
        return !isPlayerProjectile();
    }

    public boolean isDeflectableByArenaShield() {
        return false;
    }

    public boolean isDeflectableBySword() {
        return !isPlayerProjectile();
    }

    public abstract void render(Graphics g, int xLevelOffset, int yLevelOffset);

    public void renderHitBox(Graphics g, int xLevelOffset, int yLevelOffset, Color color) {
        if (!DebugSettings.getInstance().isDebugMode()) return;
        g.setColor(color);
        g.drawRect((int) hitBox.x - xLevelOffset, (int) hitBox.y - yLevelOffset, (int) hitBox.width, (int) hitBox.height);
    }

    public abstract Shape getShapeBounds();

    @Override
    public Rectangle2D.Double getHitBox() {
        return hitBox;
    }

    public boolean isAlive() {
        return alive;
    }

    public void setAlive(boolean alive) {
        this.alive = alive;
    }

    public Direction getDirection() {
        return direction;
    }

    public int getAnimIndex() {
        return animIndex;
    }
}