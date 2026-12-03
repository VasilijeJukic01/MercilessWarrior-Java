package platformer.gameplay.entities.enemies.boss.roric;

import platformer.engine.animation.Anim;
import platformer.engine.animation.SpriteManager;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.roric.RoricCloneEvent;
import platformer.gameplay.entities.Direction;
import platformer.gameplay.entities.enemies.EnemyManager;
import platformer.gameplay.entities.enemies.boss.Roric;
import platformer.gameplay.entities.player.Player;
import platformer.world.gameObjects.ObjectManager;
import platformer.gameplay.projectiles.ProjectileFactory;
import platformer.gameplay.projectiles.types.RoricArrow;
import platformer.gameplay.spells.SpellManager;
import platformer.ui.overlays.hud.BossInterface;

import java.awt.*;

/**
 * A temporary spectral clone of Roric.
 * Supports grounded volley clones and high-altitude Aerial Sniper Clones that vanish immediately after firing.
 */
public class RoricClone extends Roric {

    private final boolean sniperMode;
    private boolean attackStarted = false;
    private boolean sniperFired = false;
    private int sniperWaitTicks = 0;
    private int postFireTicks = 0;
    private double lockedSniperAngle = Math.PI * 0.5;

    public RoricClone(int xPos, int yPos, boolean sniperMode) {
        super(xPos, yPos);
        this.sniperMode = sniperMode;
        if (sniperMode) {
            this.animSpeed = 10;
            setInAir(true);
        }
    }

    @Override
    public void update(int[][] levelData, Player player, SpellManager spellManager, EnemyManager enemyManager, ObjectManager objectManager, BossInterface bossInterface) {
        if (!alive) return;

        if (sniperMode) {
            updateAerialSniperClone(player);
            return;
        }
        if (!attackStarted) {
            setEnemyAction(Anim.ATTACK_2);
            attackStarted = true;
        }

        updateAnimation();
        updateAttackBox();

        if (getEnemyAction() == Anim.ATTACK_2 && getAnimIndex() == 9 && !isAttackCheck()) {
            getAudioHandler().playArrowShot();
            ProjectileFactory.createRoricArrow(this, 1.1, RoricArrow.Mode.STANDARD);
            setAttackCheck(true);
        }
    }

    private void updateAerialSniperClone(Player player) {
        if (!sniperFired) {
            sniperWaitTicks++;
            aimAtPlayer(player);
            setCinematicPose(Anim.SPELL_2, 5, getDirection(), true);
            if (player != null && sniperWaitTicks <= 68) {
                lockedSniperAngle = Math.atan2(player.getHitBox().getCenterY() - getHitBox().getCenterY(), player.getHitBox().getCenterX() - getHitBox().getCenterX());
            }
            float prog = Math.min(1.0f, sniperWaitTicks / 100.0f);
            setSniperTelegraph(true, lockedSniperAngle, prog);
            if (sniperWaitTicks >= 105) fireSniperShotNow();
            return;
        }

        postFireTicks++;
        if (postFireTicks >= 16) {
            finishAnimation();
        }
    }

    /**
     * Fires this Aerial Sniper Clone's diagonal sniper arrow straight down its locked sightline on the Phase 3.
     */
    public void fireSniperShotNow() {
        if (!alive || !sniperMode || sniperFired) return;
        sniperFired = true;
        postFireTicks = 0;
        setSniperTelegraph(false, 0.0, 0.0f);
        getAudioHandler().playSniperShot();
        ProjectileFactory.createRoricSniperAngledArrow(this, lockedSniperAngle);
        setCinematicPose(Anim.SPELL_2, 6, getDirection(), true);
    }

    public void aimAtPlayer(Player player) {
        if (player == null) return;
        if (player.getHitBox().getCenterX() < this.getHitBox().getCenterX()) {
            setDirection(Direction.LEFT);
        }
        else setDirection(Direction.RIGHT);
    }

    public boolean shatter() {
        if (!alive) return false;
        this.alive = false;
        setSniperTelegraph(false, 0.0, 0.0f);
        getAudioHandler().playCloneShatter();
        EventBus.getInstance().publish(new RoricCloneEvent(new Point((int) getHitBox().getCenterX(), (int) getHitBox().getCenterY())));
        return true;
    }

    protected void finishAnimation() {
        this.alive = false;
        setSniperTelegraph(false, 0.0, 0.0f);
        EventBus.getInstance().publish(new RoricCloneEvent(new Point((int) getHitBox().getCenterX(), (int) getHitBox().getCenterY())));
    }

    @Override
    protected void updateAnimation() {
        animTick++;
        if (animTick >= animSpeed) {
            animTick = 0;
            animIndex++;
            if (animIndex >= SpriteManager.getInstance().getAnimFrames(getEnemyType(), entityState)) {
                this.finishAnimation();
            }
        }
    }

    public boolean isSniperMode() {
        return sniperMode;
    }

    @Override
    public boolean isParryWindup() {
        return false;
    }

    @Override
    public boolean isVisible() {
        return true;
    }

    public void kill() {
        this.alive = false;
        setSniperTelegraph(false, 0.0, 0.0f);
    }
}