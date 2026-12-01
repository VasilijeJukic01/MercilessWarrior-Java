package platformer.model.gameObjects;

import platformer.audio.Audio;
import platformer.debug.logger.Logger;
import platformer.debug.logger.Message;
import platformer.event.EventBus;
import platformer.event.events.BrickDestroyedEvent;
import platformer.event.events.CrateDestroyedEvent;
import platformer.model.gameObjects.objects.*;
import platformer.model.gameObjects.objects.traps.RoricTrap;
import platformer.model.projectiles.Projectile;
import platformer.model.projectiles.types.Fireball;
import platformer.model.spells.types.Flame;

import java.awt.geom.Rectangle2D;
import java.util.List;

/**
 * Class that handles breaking and burning of destructible game objects.
 */
public class ObjectBreakHandler {

    private final ObjectManager objectManager;

    public ObjectBreakHandler(ObjectManager objectManager) {
        this.objectManager = objectManager;
    }

    /**
     * Checks if an object should be broken or burned by an attack or active flame spell.
     */
    public void checkObjectBreak(Rectangle2D.Double attackBox, Flame flame, int flipSign) {
        for (Container container : getObjects(Container.class)) {
            if (!container.isAlive() || container.animate) continue;

            boolean isFlame = flame.getHitBox().intersects(container.getHitBox()) && flame.isActive();
            if (attackBox.intersects(container.getHitBox()) || isFlame) {
                breakContainer(container);
            }
        }

        for (Barricade barricade : getObjects(Barricade.class)) {
            if (!barricade.isSolidActive()) continue;
            if (flame.isActive() && flame.getHitBox().intersects(barricade.getHitBox())) {
                barricade.applyFlameTick();
            }
            else if (!flame.isActive() && attackBox.intersects(barricade.getHitBox())) {
                barricade.hitBySword(flipSign);
            }
        }

        for (Water water : getObjects(Water.class)) {
            if (attackBox.intersects(water.getHitBox())) {
                water.onAttackSlash(attackBox, flipSign);
            }
        }
        for (Lava lava : getObjects(Lava.class)) {
            if (lava.intersects(attackBox)) {
                lava.onAttackSlash(attackBox, flipSign);
            }
        }

        for (RoricTrap trap : getObjects(RoricTrap.class)) {
            if (trap.isAlive() && attackBox.intersects(trap.getHitBox())) {
                trap.hit(10);
            }
        }
    }

    /**
     * Checks if an object should be broken by an enemy attack.
     */
    public void checkObjectBreakByEnemy(Rectangle2D.Double attackBox) {
        for (Container container : getObjects(Container.class)) {
            if (!container.isAlive() || container.animate) continue;

            if (attackBox.intersects(container.getHitBox())) {
                breakContainerByEnemy(container);
            }
        }

        for (Water water : getObjects(Water.class)) {
            if (attackBox.intersects(water.getHitBox())) {
                water.onAttackSlash(attackBox, 0);
            }
        }
    }

    /**
     * Breaks a container when the player is pushed into it.
     *
     * @param container The container that was pushed into.
     */
    public void breakContainerOnPush(Container container) {
        container.setAnimate(true);
        Audio.getInstance().getAudioPlayer().playCrateSound();
        Logger.getInstance().notify("Player was pushed into a container, breaking it.", Message.INFORMATION);
    }

    /**
     * Checks if a projectile should break or ignite an object.
     */
    public void checkProjectileBreak(List<Projectile> projectiles) {
        for (Container container : getObjects(Container.class)) {
            if (!container.isAlive() || container.animate) continue;

            for (Projectile projectile : projectiles) {
                if (projectile.isAlive()) {
                    if (projectile.getShapeBounds().intersects(container.getHitBox())) breakContainer(container);
                }
            }
        }

        for (Brick brick : getObjects(Brick.class)) {
            if (!brick.isAlive() || brick.animate) continue;

            for (Projectile projectile : projectiles) {
                if (projectile.isAlive()) {
                    if (projectile.getShapeBounds().intersects(brick.getHitBox())) breakBrick(brick);
                }
            }
        }

        for (Barricade barricade : getObjects(Barricade.class)) {
            if (!barricade.isSolidActive()) continue;

            for (Projectile projectile : projectiles) {
                if (projectile.isAlive() && projectile instanceof Fireball && projectile.getShapeBounds().intersects(barricade.getHitBox())) {
                    barricade.igniteByFireball();
                    projectile.setAlive(false);
                }
            }
        }
    }

    private void breakContainer(Container container) {
        container.setAnimate(true);
        Audio.getInstance().getAudioPlayer().playCrateSound();
        Logger.getInstance().notify("Player breaks container.", Message.NOTIFICATION);
        EventBus.getInstance().publish(new CrateDestroyedEvent(container));
    }

    private void breakContainerByEnemy(Container container) {
        container.setAnimate(true);
        Audio.getInstance().getAudioPlayer().playCrateSound();
        Logger.getInstance().notify("Enemy breaks container.", Message.NOTIFICATION);
    }


    private void breakBrick(Brick brick) {
        brick.setAnimate(true);
        Logger.getInstance().notify("Player breaks brick.", Message.NOTIFICATION);
        EventBus.getInstance().publish(new BrickDestroyedEvent(brick));
    }

    private <T extends GameObject> List<T> getObjects(Class<T> objectType) {
        return objectManager.getObjects(objectType);
    }
}