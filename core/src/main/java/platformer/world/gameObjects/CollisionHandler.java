package platformer.world.gameObjects;

import platformer.gameplay.entities.Direction;
import platformer.gameplay.entities.Entity;
import platformer.world.levels.LevelManager;

import java.awt.geom.Rectangle2D;

import static platformer.engine.physics.CollisionDetector.canMoveHere;

/**
 * Handles polymorphic solid, standable, and gravity collisions between entities and {@link GameObject}s.
 */
public class CollisionHandler {

    private final LevelManager levelManager;
    private final ObjectManager objectManager;

    public CollisionHandler(LevelManager levelManager, ObjectManager objectManager) {
        this.levelManager = levelManager;
        this.objectManager = objectManager;
    }

    /**
     * Checks if an entity is colliding with a solid object.
     *
     * @param hitbox The hitbox of the entity.
     * @param dx The desired change in the entity's X coordinate.
     * @return The new X coordinate of the entity after collision resolution.
     */
    private Rectangle2D.Double getSweptHitbox(Rectangle2D.Double hitbox, double dx) {
        double x = dx > 0 ? hitbox.x : hitbox.x + dx;
        double width = dx > 0 ? hitbox.width + dx : hitbox.width - dx;
        return new Rectangle2D.Double(x, hitbox.y, width, hitbox.height);
    }

    /**
     * Checks for collision with horizontally blocking solid objects and resolves the X displacement.
     */
    public double checkSolidObjectCollision(Rectangle2D.Double hitbox, double dx) {
        Rectangle2D.Double sweptHitbox = getSweptHitbox(hitbox, dx);

        for (GameObject obj : objectManager.getAllObjects()) {
            if (obj.isAlive() && obj.blocksHorizontalMovement() && obj.getHitBox().intersects(sweptHitbox)) {
                if (dx > 0) return obj.getHitBox().x - hitbox.x - hitbox.width - 1;
                else return obj.getHitBox().x + obj.getHitBox().width - hitbox.x + 1;
            }
        }
        return dx;
    }

    /**
     * Checks if an entity is touching a specific type of game object.
     *
     * @param entity The entity.
     * @return true if the entity is touching the game object, false otherwise.
     */
    public boolean isTouchingStandableObject(Entity entity) {
        if (entity == null) return false;
        for (GameObject obj : objectManager.getAllObjects()) {
            if (obj.isAlive() && obj.isStandableSurface() && obj.getHitBox().intersects(entity.getHitBox())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks if an entity is glitched inside a specific type of game object.
     *
     * @param entity The entity.
     * @return true if the entity is glitched inside the game object, false otherwise.
     */
    public boolean isTouchingFollowerSurface(Entity entity) {
        if (entity == null) return false;
        for (GameObject obj : objectManager.getAllObjects()) {
            if (obj.isAlive() && (obj.isStandableSurface() || obj.isOneWayPlatform()) && obj.getHitBox().intersects(entity.getHitBox())) {
                return true;
            }
        }
        return false;
    }

    public boolean isGlitchedInObject(Entity entity) {
        if (entity == null) return false;
        for (GameObject obj : objectManager.getAllObjects()) {
            if (obj.isAlive() && obj.canGlitchEntityInside() && obj.isStandableSurface() && checkTouch(obj, entity.getHitBox(), "Y", 2)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Gets the X coordinate of the boundary of an object that the player is colliding with.
     *
     * @param hitBox The hitbox of the player.
     * @param dx The desired change in the player's X coordinate.
     * @return The X coordinate of the object's boundary.
     */
    public double getXObjectBound(Rectangle2D.Double hitBox, double dx) {
        for (GameObject o : objectManager.getAllObjects()) {
            if (!o.isAlive() || !o.isStandableSurface()) continue;
            if (checkTouch(o, hitBox, "X", 0)) return hittingObjectBySide(o, hitBox, dx);
            if (checkTouch(o, hitBox, "Y", 0)) return standingOnObject(hitBox, dx);
        }
        return hitBox.x;
    }

    /**
     * Checks if an entity is touching a specific game object.
     *
     * @param o The game object.
     * @param hitBox The hitbox of the entity.
     * @param axis The axis ("X" or "Y") to check.
     * @param offset The offset to apply to the hitbox's position.
     * @return true if the entity is touching the game object, false otherwise.
     */
    private boolean checkTouch(GameObject o, Rectangle2D.Double hitBox, String axis, double offset) {
        int x = (int) hitBox.x, y = (int) hitBox.y;
        int width = (int) hitBox.width, height = (int) hitBox.height;

        if (o.isAlive() && o.isStandableSurface()) {
            if (axis.equals("X")) {
                if (o.getHitBox().contains(x, y)) return true;
                if (o.getHitBox().contains(x + width, y)) return true;
                if (o.getHitBox().contains(x, y + height - 5)) return true;
                return o.getHitBox().contains(x + width, y + height - 5);
            }
            else if (axis.equals("Y")) {
                if (o.getHitBox().contains(x + offset, y + height + 3)) return true;
                return o.getHitBox().contains(x + width - offset, y + height + 3);
            }
        }
        return false;
    }

    /**
     * Returns the game object that the player is colliding with.
     *
     * @param direction The direction of the player's movement.
     * @param hitBox The hitbox of the player.
     * @return The game object that the player is colliding with.
     */
    private GameObject getCollidingStandableObject(Direction direction, Rectangle2D.Double hitBox) {
        for (GameObject o : objectManager.getAllObjects()) {
            if (o.isAlive() && o.isStandableSurface() && checkTouch(o, hitBox, "X", 0)) {
                if (o.getHitBox().x < hitBox.x && direction == Direction.LEFT) return o;
                else if (o.getHitBox().x > hitBox.x && direction == Direction.RIGHT) return o;
            }
        }
        return null;
    }

    /**
     * Determines the new X coordinate of the player when they are hitting an object.
     *
     * @param o The game object that the player is hitting.
     * @param hitBox The hitbox of the player.
     * @param dx The desired change in the player's X coordinate.
     * @return The new X coordinate of the player.
     */
    private double hittingObjectBySide(GameObject o, Rectangle2D.Double hitBox, double dx) {
        if (o.getHitBox().x < hitBox.x && dx > 0) {
            if (canMove(hitBox.x + 1, hitBox.y, hitBox.width, hitBox.height)) return hitBox.x + 1;
        }
        else if (o.getHitBox().x > hitBox.x && dx < 0) {
            if (canMove(hitBox.x - 1, hitBox.y, hitBox.width, hitBox.height)) return hitBox.x - 1;
        }
        return hitBox.x;
    }

    private double standingOnObject(Rectangle2D.Double hitBox, double dx) {
        GameObject left = getCollidingStandableObject(Direction.LEFT, hitBox);
        GameObject right = getCollidingStandableObject(Direction.RIGHT, hitBox);

        if (dx < 0 && left == null) {
            if (canMove(hitBox.x - 1, hitBox.y, hitBox.width, hitBox.height)) return hitBox.x - 1;
        }
        else if (dx > 0 && right == null) {
            if (canMove(hitBox.x + 1, hitBox.y, hitBox.width, hitBox.height)) return hitBox.x + 1;
        }
        else if (dx < 0 && left.isAlive()) {
            double x = left.getHitBox().x + left.getHitBox().width;
            if (canMove(x, hitBox.y, hitBox.width, hitBox.height)) return x;
        }
        else if (dx > 0 && right.isAlive()) {
            double x = right.getHitBox().x - hitBox.width;
            if (canMove(x, hitBox.y, hitBox.width, hitBox.height)) return x;
        }
        return hitBox.x;
    }

    private boolean isObjectInAir(GameObject object) {
        for (GameObject other : objectManager.getAllObjects()) {
            if (other != object && other.isAlive() && other.isStandableSurface() && other.getHitBox().intersects(object.getHitBox())) {
                return false;
            }
        }
        return canMove(object.getHitBox().x, object.getHitBox().y + 1, object.getHitBox().width, object.getHitBox().height);
    }

    private void landObject(GameObject gameObject) {
        boolean isSafe = true;
        while (isSafe) {
            isSafe = isObjectInAir(gameObject);
            if (isSafe) {
                double xPos = gameObject.getHitBox().x;
                double yPos = gameObject.getHitBox().y + 1;
                if (canMove(xPos, yPos, gameObject.getHitBox().width, gameObject.getHitBox().height)) {
                    gameObject.getHitBox().y += 1;
                }
            }
            else {
                gameObject.getHitBox().y += 2;
                gameObject.setOnGround(true);
            }
        }
    }

    /**
     * Updates the state of all game objects of a specific type that are in the air.
     */
    public void updateObjectInAir() {
        for (GameObject obj : objectManager.getAllObjects()) {
            if (!obj.isAlive() || !obj.isAffectedByGravity()) continue;
            if (isObjectInAir(obj)) obj.setOnGround(false);
            if (!obj.isOnGround) landObject(obj);
        }
    }

    // Helper
    private boolean canMove(double x, double y, double w, double h) {
        return canMoveHere(x, y, w, h, levelManager.getCurrentLevel().getLvlData());
    }
}