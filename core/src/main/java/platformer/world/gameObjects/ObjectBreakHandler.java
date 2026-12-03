package platformer.world.gameObjects;

import platformer.engine.core.GameContext;
import platformer.gameplay.projectiles.Projectile;
import platformer.gameplay.spells.types.Flame;

import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * Dispatches player melee, flame, push, enemy, and projectile interactions polymorphically to {@link GameObject}s.
 */
public class ObjectBreakHandler {

    private final GameContext context;
    private final ObjectManager objectManager;

    public ObjectBreakHandler(GameContext context, ObjectManager objectManager) {
        this.context = context;
        this.objectManager = objectManager;
    }

    public void checkObjectBreak(Rectangle2D.Double attackBox, Flame flame, int flipSign) {
        List<GameObject> snapshot = new ArrayList<>(objectManager.getAllObjects());
        boolean flameActive = flame != null && flame.isActive();

        for (GameObject obj : snapshot) {
            if (!obj.isAlive()) continue;
            if (flameActive && obj.intersects(flame.getHitBox())) {
                obj.onPlayerFlame(flame.getHitBox(), context);
            }
            else if (!flameActive && obj.intersects(attackBox)) {
                obj.onPlayerAttack(attackBox, flipSign, context);
            }
        }
    }

    public void checkObjectBreakByEnemy(Rectangle2D.Double attackBox) {
        List<GameObject> snapshot = new ArrayList<>(objectManager.getAllObjects());
        for (GameObject obj : snapshot) {
            if (obj.isAlive() && obj.intersects(attackBox)) {
                obj.onEnemyAttack(attackBox, context);
            }
        }
    }

    public void checkObjectBreakByPush(Rectangle2D.Double playerBox) {
        List<GameObject> snapshot = new ArrayList<>(objectManager.getAllObjects());
        for (GameObject obj : snapshot) {
            if (obj.isAlive() && obj.intersects(playerBox)) {
                obj.onPlayerPush(playerBox, context);
            }
        }
    }

    public void checkProjectileBreak(List<Projectile> projectiles) {
        List<GameObject> snapshot = new ArrayList<>(objectManager.getAllObjects());
        for (GameObject obj : snapshot) {
            if (!obj.isAlive()) continue;
            for (Projectile projectile : projectiles) {
                if (projectile.isAlive() && projectile.getShapeBounds().intersects(obj.getHitBox())) {
                    obj.onProjectileHit(projectile, context);
                }
            }
        }
    }
}