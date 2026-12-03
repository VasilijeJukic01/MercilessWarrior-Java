package platformer.gameplay.entities.follower.behavior;

import platformer.engine.animation.Anim;
import platformer.gameplay.entities.Direction;
import platformer.gameplay.entities.enemies.Enemy;
import platformer.gameplay.entities.follower.Follower;
import platformer.gameplay.entities.player.Player;
import platformer.engine.physics.CollisionDetector;

import java.util.List;
import java.util.Random;

import static platformer.shared.constants.Constants.SCALE;
import static platformer.shared.constants.Constants.TILES_SIZE;

public class AnitaBehavior implements FollowerBehavior {

    private final int AGGRO_RANGE = TILES_SIZE * 5;
    private final int ATTACK_RANGE = (int) (TILES_SIZE * 1.6);
    private final int COOLDOWN_TIME = 220;
    private final int LEASH_RANGE = TILES_SIZE * 8;

    // State
    private Enemy currentTarget;
    private int cooldownTick = 0;
    private final Random rand = new Random();

    @Override
    public void update(Follower host, Player player, int[][] levelData, List<Enemy> enemies) {
        double distToPlayerX = Math.abs(player.getHitBox().x - host.getHitBox().x);
        double distToPlayerY = Math.abs(player.getHitBox().y - host.getHitBox().y);
        if (distToPlayerX > LEASH_RANGE || distToPlayerY > TILES_SIZE * 3) {
            currentTarget = null;
            cooldownTick = 0;
            host.setMoveTarget(player.getHitBox().x);
            return;
        }

        if (currentTarget != null) {
            if (!currentTarget.isAlive()
                    || Math.abs(currentTarget.getHitBox().x - player.getHitBox().x) > AGGRO_RANGE * 1.3
                    || Math.abs(currentTarget.getHitBox().y - host.getHitBox().y) > TILES_SIZE * 1.5
                    || !isPathSafe(host, currentTarget, levelData)) {
                currentTarget = null;
            }
        }

        if (cooldownTick > 0) {
            cooldownTick--;
            if (currentTarget != null && currentTarget.isAlive()) {
                double dx = currentTarget.getHitBox().getCenterX() - host.getHitBox().getCenterX();
                host.setDirection(dx >= 0 ? Direction.RIGHT : Direction.LEFT);
                if (Math.abs(dx) <= ATTACK_RANGE * 1.2 && (currentTarget.isParryWindup() || currentTarget.isAttacking())) {
                    host.activateGuard(25);
                }
                host.setMoveTarget(host.getHitBox().x);
            }
            else host.setMoveTarget(player.getHitBox().x);
            return;
        }

        if (host.isBusy()) {
            if (currentTarget == null) {
                host.setMoveTarget(player.getHitBox().x);
            }
            return;
        }
        if (currentTarget == null) {
            currentTarget = findBestTarget(host, player, enemies, levelData);
        }

        // Fight
        if (currentTarget != null) {
            double dist = Math.abs(currentTarget.getHitBox().x - host.getHitBox().x);
            // Face target
            if (currentTarget.getHitBox().x > host.getHitBox().x) host.setDirection(Direction.RIGHT);
            else host.setDirection(Direction.LEFT);

            if (dist <= ATTACK_RANGE) {
                host.setMoveTarget(host.getHitBox().x);
                host.requestAttack();
                setRandomAttackAnim(host);
                cooldownTick = COOLDOWN_TIME + rand.nextInt(55);
            }
            else {
                host.setMoveTarget(currentTarget.getHitBox().x);
            }
        }
        else {
            host.setMoveTarget(player.getHitBox().x);
        }
    }

    @Override
    public void onAttackFrame(Follower host, int animIndex, List<Enemy> enemies) {
        if (host.getEntityState() == Anim.SPELL_1) {
            handleWindFlurryFrame(host, animIndex, enemies);
        }
        else if (animIndex == 2) {
            host.getAudioHandler().playMeleeAttack();
            host.performAttackLunge(4 * SCALE, false);
            applyDamageToEnemies(host, enemies, 2.0, false);
        }
    }

    /**
     * Executes Anita's 5-slash Wind Flurry.
     */
    private void handleWindFlurryFrame(Follower host, int animIndex, List<Enemy> enemies) {
        if (animIndex == 1 || animIndex == 12) {
            host.getAudioHandler().playSpellAttack();
            host.performAttackLunge(7 * SCALE, true);
            applyDamageToEnemies(host, enemies, 1.5, true);
        }
        else if (animIndex == 4 || animIndex == 8) {
            host.getAudioHandler().playMeleeAttack();
            host.performAttackLunge(6 * SCALE, true);
            applyDamageToEnemies(host, enemies, 1.5, false);
        }
        else if (animIndex == 15) {
            host.getAudioHandler().playMeleeAttack();
            host.performAttackLunge(8 * SCALE, true);
            applyDamageToEnemies(host, enemies, 2.5, true);
        }
    }

    private void applyDamageToEnemies(Follower host, List<Enemy> enemies, double damage, boolean applyWindFreeze) {
        if (enemies == null) return;
        for (Enemy e : enemies) {
            if (e.isAlive() && e.getEnemyAction() != Anim.DEATH && host.getAttackBox().intersects(e.getHitBox())) {
                if (e.getEnemyAction() == Anim.BLOCK) continue;
                e.hit(damage, false, false);

                // Pushback
                if (e.getHitBox().x > host.getHitBox().x) e.setPushDirection(Direction.RIGHT);
                else e.setPushDirection(Direction.LEFT);
                if (applyWindFreeze) e.freeze(80);
            }
        }
    }

    /**
     * Scans the environment to find the most optimal enemy to attack.
     * <p>
     * An enemy is only considered a valid target if:
     * 1. They are alive.
     * 2. They are within the {@code AGGRO_RANGE}.
     * 3. They are roughly on the same vertical elevation.
     * 4. There is a safe, walkable path between Anita and the enemy (checked via {@link #isPathSafe}).
     *
     * @param host      Anita's physical body.
     * @param player    The player entity.
     * @param enemies   The list of all enemies.
     * @param levelData The level collision map.
     * @return          The closest valid {@link Enemy}, or {@code null} if no safe targets exist.
     */
    private Enemy findBestTarget(Follower host, Player player, List<Enemy> enemies, int[][] levelData) {
        Enemy best = null;
        double minDist = Double.MAX_VALUE;

        for (Enemy e : enemies) {
            if (!e.isAlive()) continue;

            double distToPlayer = Math.abs(e.getHitBox().x - player.getHitBox().x);
            if (distToPlayer > AGGRO_RANGE) continue;
            if (Math.abs(e.getHitBox().y - host.getHitBox().y) > TILES_SIZE * 1.5) continue;

            if (!isPathSafe(host, e, levelData)) continue;
            if (distToPlayer < minDist) {
                minDist = distToPlayer;
                best = e;
            }
        }
        return best;
    }

    private boolean isPathSafe(Follower host, Enemy target, int[][] levelData) {
        int startX = (int) (host.getHitBox().x / TILES_SIZE);
        int endX = (int) (target.getHitBox().x / TILES_SIZE);
        int y = (int) ((host.getHitBox().y + host.getHitBox().height + 5) / TILES_SIZE);

        int step = (startX < endX) ? 1 : -1;
        for (int i = startX; i != endX; i += step) {
            if (i < 0 || i >= levelData.length) return false;
            if (!CollisionDetector.isTileSolid(i, y, levelData)) return false;
        }
        return true;
    }

    private void setRandomAttackAnim(Follower host) {
        int r = rand.nextInt(20);
        if (r < 7) host.setEnemyActionNoReset(Anim.ATTACK_1);
        else if (r < 14) host.setEnemyActionNoReset(Anim.ATTACK_2);
        else host.setEnemyActionNoReset(Anim.SPELL_1);
    }
}