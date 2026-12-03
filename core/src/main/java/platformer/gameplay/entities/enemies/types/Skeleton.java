package platformer.gameplay.entities.enemies.types;

import platformer.engine.animation.Anim;
import platformer.engine.audio.Audio;
import platformer.gameplay.entities.Cooldown;
import platformer.gameplay.entities.Direction;
import platformer.gameplay.entities.Entity;
import platformer.gameplay.entities.enemies.Enemy;
import platformer.gameplay.entities.enemies.EnemyType;
import platformer.gameplay.entities.player.Player;

import java.awt.geom.Rectangle2D;

import static platformer.engine.physics.CollisionDetector.isEntityOnFloor;

public class Skeleton extends Enemy {

    public Skeleton(int xPos, int yPos) {
        this(xPos, yPos, EnemyType.SKELETON);
    }

    public Skeleton(int xPos, int yPos, EnemyType variantType) {
        super(xPos, yPos, variantType);
        initAttackBox();
    }

    private void initAttackBox() {
        this.attackBox = new Rectangle2D.Double(xPos, yPos - 1, definition.getAttackBoxWidth(), definition.getAttackBoxHeight());
    }

    @Override
    public boolean hit(double damage, boolean enableBlock, boolean hitSound) {
        if (entityState == Anim.DEATH || !alive) return false;
        if (enableBlock && freezeTick == 0) {
            blockAttack();
            if (entityState == Anim.BLOCK) return true;
        }
        currentHealth -= damage;
        if (hitSound) Audio.getInstance().getAudioPlayer().playHitSound();
        if (currentHealth <= 0) {
            checkDeath();
        }
        else setEnemyAction(Anim.HIT);
        if (pushOffset == 0) pushOffsetDirection = Direction.UP;
        enemySpeed = definition.getScaledWalkSpeed();
        return true;
    }

    @Override
    public void spellHit(double damage) {
        if (entityState == Anim.DEATH || !alive) return;
        currentHealth -= damage;
        enemySpeed = 0;
        if (currentHealth <= 0) {
            checkDeath();
        }
        else {
            if (entityState == Anim.HIT) setEnemyActionNoReset(Anim.HIT);
            else setEnemyAction(Anim.HIT);
        }
    }

    private void blockAttack() {
        if (rand.nextDouble() < 0.2) {
            entityState = Anim.BLOCK;
            Audio.getInstance().getAudioPlayer().playBlockSound("Enemy");
        }
    }

    private void checkDeath() {
        playDeathSound();
        setEnemyAction(Anim.DEATH);
    }

    // Core
    private void updateBehavior(int[][] levelData, Entity target) {
        switch (entityState) {
            case IDLE, RUN, WALK, BLOCK -> moveAction(levelData, target);
            case ATTACK_1 -> attackAction(target);
            case HIT -> hitAction(levelData);
            default -> {}
        }
    }

    private void moveAction(int[][] levelData, Entity target) {
        if (canSeeEntity(levelData, target)) {
            if (isEntityCloseForAttack(target) && cooldown[Cooldown.ATTACK.ordinal()] == 0 && requestMeleeToken()) {
                faceEntity(target);
                setEnemyAction(Anim.ATTACK_1);
                return;
            }
            moveWithCombatSpacing(levelData, target, definition.getScaledRunSpeed(), definition.getMinSpacing(), definition.getRetreatSpacing());
            return;
        }
        patrolStep(levelData);
    }

    private void attackAction(Entity target) {
        if (animIndex <= 2 && !attackCheck && checkPlayerParry(target)) {
            attackCheck = true;
        }
        else if (animIndex == 3 && !attackCheck) {
            checkEntityHit(attackBox, target);
        }
    }

    private void hitAction(int[][] levelData) {
        pushBack(pushDirection, levelData, 1.5, enemySpeed);
    }

    // Update
    @Override
    public void update(int[][] levelData, Player player, Entity follower) {
        if (handleStunTick(levelData)) return;
        Entity target = getCloseTarget(player, follower);
        updateMove(levelData, target);
        updateAnimation();
        updateForwardAttackBox(definition.getAttackBoxWidth());
        if (pushOffset < 0 || pushOffsetDirection == Direction.UP) {
            updatePushOffset();
        }
    }

    private void updateMove(int[][] levelData, Entity target) {
        if (!isEntityOnFloor(hitBox, levelData)) inAir = true;
        if (inAir) updateInAir(levelData, definition.getScaledGravity(), definition.getScaledCollisionFallSpeed());
        else updateBehavior(levelData, target);
    }
}