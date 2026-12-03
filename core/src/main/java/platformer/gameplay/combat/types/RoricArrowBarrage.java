package platformer.gameplay.combat.types;

import platformer.engine.animation.Anim;
import platformer.engine.audio.Audio;
import platformer.engine.audio.types.Sound;
import platformer.engine.controller.KeyboardController;
import platformer.engine.core.Framework;
import platformer.engine.core.GameContext;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.effects.HitStopEvent;
import platformer.gameplay.combat.CombatSequence;
import platformer.vfx.effects.particles.DustType;
import platformer.gameplay.entities.Direction;
import platformer.gameplay.entities.enemies.boss.Roric;
import platformer.gameplay.entities.enemies.boss.roric.RoricPhaseManager;
import platformer.gameplay.entities.enemies.boss.roric.RoricState;
import platformer.gameplay.entities.player.Player;
import platformer.gameplay.entities.player.PlayerAction;
import platformer.engine.physics.CollisionDetector;
import platformer.ui.buttons.UIButtonRenderer;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static platformer.shared.constants.Constants.*;

/**
 * Parry-activated Emerald Arrow Barrage minigame for the Roric boss fight.
 * Runs a 6-shot accelerating deflection sequence culminating in a golden counter-return shot.
 */
public class RoricArrowBarrage implements CombatSequence {

    private enum State {
        INACTIVE,
        VAULT_LAUNCH,
        BARRAGE_SHOT,
        SHOT_PAUSE,
        COUNTER_RETURN,
        DESCEND
    }

    private enum ShotType {
        EMERALD_SLASH,
        GOLDEN_SHIELD
    }

    private record BarrageShot(ShotType type, double originX, double originY, int windowTicks, int playerFaceDir, boolean isClimaxFinisher) {}

    private static class DeflectedStreak {
        double x, y, vx, vy;
        final Color color;
        float life = 1.0f;

        DeflectedStreak(double x, double y, double vx, double vy, Color color) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.color = color;
        }
    }

    private static final int VAULT_TICKS = 16;
    private static final int PAUSE_TICKS = 10;
    private static final int COUNTER_TICKS = 18;
    private static final int DESCEND_TICKS = 14;
    private static final double PERFECT_DELTA = 0.24;
    private static final double GOOD_DELTA = 0.48;
    private static final int COOLDOWN_TICKS = 450;
    private static final int MAX_TOTAL_TICKS = 1600;
    private static final long MIN_PHASE_RUNWAY_MS = 4000L;

    private static final Color EMERALD_BRIGHT = new Color(90, 255, 165);
    private static final Color GOLD_BRIGHT = new Color(255, 215, 65);
    private static final Color CRIMSON_MISS = new Color(255, 65, 85);

    private GameContext context;
    private final Random rand = new Random();

    private State state = State.INACTIVE;
    private Roric roric;
    private int stateTick = 0;
    private int totalActiveTicks = 0;
    private int cooldownTicks = 0;

    private double arenaCenterX, arenaFloorY, skyAnchorY;
    private double rStartX, rStartY, rEndX, rEndY;
    private double pStartX, pStartY, pAnchorX, pAnchorY;

    private final List<BarrageShot> shots = new ArrayList<>();
    private final List<DeflectedStreak> deflectedStreaks = new ArrayList<>();
    private int shotIndex = 0;
    private int deflectedCount = 0;
    private int perfectCount = 0;
    private int currentStreak = 0;
    private boolean chimePlayed = false;
    private int flareTick = 0;
    private Color flareColor = EMERALD_BRIGHT;
    private double playerLungeOffsetX = 0.0;
    private double playerLungeOffsetY = 0.0;
    private double counterArrowX, counterArrowY;
    private double counterStartX, counterStartY;

    public void wire(GameContext context) {
        this.context = context;
    }

    public boolean tryStart(Roric targetRoric) {
        if (context == null || state != State.INACTIVE || cooldownTicks > 0 || targetRoric == null || !targetRoric.isAlive()) {
            return false;
        }
        if (context.getCombatSequenceManager() != null && context.getCombatSequenceManager().hasActiveSequence()) {
            return false;
        }
        Player player = context.getPlayer();
        if (player == null || player.getCurrentHealth() <= 0) return false;
        if (player.getUltimateHandler() != null && player.getUltimateHandler().isActive()) return false;
        if (!hasSafeMusicalRunway(targetRoric)) return false;

        this.roric = targetRoric;
        this.cooldownTicks = COOLDOWN_TICKS;
        this.totalActiveTicks = 0;
        this.shotIndex = 0;
        this.deflectedCount = 0;
        this.perfectCount = 0;
        this.currentStreak = 0;
        this.playerLungeOffsetX = 0;
        this.playerLungeOffsetY = 0;
        this.deflectedStreaks.clear();
        this.flareTick = 18;
        this.flareColor = EMERALD_BRIGHT;

        int[][] lvlData = context.getLevelManager().getCurrentLevel().getLvlData();
        double arenaWidth = lvlData.length * TILES_SIZE;
        this.arenaCenterX = arenaWidth * 0.5;
        this.arenaFloorY = CollisionDetector.getGroundY(arenaCenterX, Math.min(player.getHitBox().y, 5.0 * TILES_SIZE), lvlData);
        this.skyAnchorY = Math.max(TILES_SIZE * 2.4, arenaFloorY - (TILES_SIZE * 5.2));

        player.cancelAttackForMobility();
        player.resetDirections();
        player.removeActions(PlayerAction.DASH, PlayerAction.DASH_HIT, PlayerAction.BLOCK, PlayerAction.CAN_BLOCK, PlayerAction.MOVE);
        player.setInAir(false);
        player.setAirSpeed(0);
        if (context.getGameState() != null && context.getGameState().getStateController() != null) {
            context.getGameState().getStateController().resetKeys();
        }

        roric.setInCombatSequence(true);
        roric.getAttackHandler().interruptAndIdle();
        roric.setVisible(true);
        roric.setInAir(true);
        roric.setAirSpeed(0);
        roric.setXSpeed(0);

        context.getProjectileManager().reset();
        context.getSpellManager().reset();
        context.getScreenEffectsManager().setLetterboxActive(true);
        context.getLightManager().overrideAmbientDarkness(190);
        context.getRainManager().setStormIntensity(2.75);
        context.getScreenEffectsManager().triggerShake(14, 8.5);
        context.getScreenEffectsManager().triggerLightningStrobe(EMERALD_BRIGHT, 145, false);

        Audio.getInstance().getAudioPlayer().playBlockSound("Player");

        buildRandomizedBarrageSequence();
        setupVaultLaunch(player);
        return true;
    }

    private boolean hasSafeMusicalRunway(Roric targetRoric) {
        RoricPhaseManager.RoricPhase phase = targetRoric.getPhaseManager().getCurrentPhase();
        if (phase == RoricPhaseManager.RoricPhase.BRIDGE || phase == RoricPhaseManager.RoricPhase.STORM || phase == RoricPhaseManager.RoricPhase.VICTORY) {
            return false;
        }
        long elapsed = targetRoric.getPhaseManager().getFightElapsedMs();
        long[] boundaries = {92750L, 162000L};
        for (long b : boundaries) {
            if (elapsed < b && (b - elapsed) < MIN_PHASE_RUNWAY_MS) {
                return false;
            }
        }
        return true;
    }

    private void buildRandomizedBarrageSequence() {
        shots.clear();
        List<ShotType> typeBag = new ArrayList<>(List.of(
                ShotType.EMERALD_SLASH,
                ShotType.EMERALD_SLASH,
                ShotType.EMERALD_SLASH,
                ShotType.GOLDEN_SHIELD,
                ShotType.GOLDEN_SHIELD
        ));
        Collections.shuffle(typeBag, rand);
        typeBag.add(rand.nextBoolean() ? ShotType.GOLDEN_SHIELD : ShotType.EMERALD_SLASH);

        double[] baseOffsetsX = {-5.2, 5.2, -3.6, 3.8, -4.6, 0.0};
        double[] baseOffsetsY = {0.25, -0.15, -0.55, 0.15, -0.35, -0.65};
        int[] durations = {90, 84, 78, 74, 70, 82};
        boolean flipSides = rand.nextBoolean();

        for (int i = 0; i < durations.length; i++) {
            double sideSign = flipSides ? -1.0 : 1.0;
            double ox = arenaCenterX + (baseOffsetsX[i] * sideSign) * TILES_SIZE;
            double oy = skyAnchorY + baseOffsetsY[i] * TILES_SIZE;
            int faceDir = (i == durations.length - 1) ? (rand.nextBoolean() ? 1 : -1) : ((ox >= arenaCenterX) ? 1 : -1);
            boolean isClimax = (i == durations.length - 1);
            shots.add(new BarrageShot(typeBag.get(i), ox, oy, durations[i], faceDir, isClimax));
        }
    }

    private void setupVaultLaunch(Player player) {
        this.state = State.VAULT_LAUNCH;
        this.stateTick = 0;

        this.pStartX = player.getHitBox().x;
        this.pStartY = player.getHitBox().y;
        this.pAnchorX = arenaCenterX - (player.getHitBox().width * 0.5);
        this.pAnchorY = arenaFloorY - player.getHitBox().height - 1;

        this.rStartX = roric.getHitBox().x;
        this.rStartY = roric.getHitBox().y;
        BarrageShot first = shots.get(0);
        this.rEndX = first.originX - (roric.getHitBox().width * 0.5);
        this.rEndY = first.originY - (roric.getHitBox().height * 0.5);

        player.setUltimateAnimation(Anim.DASH, 2);
        roric.setCinematicPose(Anim.JUMP_FALL, 5, first.originX < arenaCenterX ? Direction.RIGHT : Direction.LEFT, true);
    }

    @Override
    public boolean onAttackInput() {
        if (state == State.BARRAGE_SHOT) {
            evaluatePlayerInput(ShotType.EMERALD_SLASH);
            return true;
        }
        return false;
    }

    @Override
    public boolean onShieldInput() {
        if (state == State.BARRAGE_SHOT) {
            evaluatePlayerInput(ShotType.GOLDEN_SHIELD);
            return true;
        }
        return false;
    }

    private void evaluatePlayerInput(ShotType pressedType) {
        if (shotIndex >= shots.size()) {
            setupDescend();
            return;
        }
        BarrageShot shot = shots.get(shotIndex);
        double progress = (double) stateTick / shot.windowTicks;
        double delta = Math.abs(1.0 - progress);

        if (pressedType != shot.type || delta > GOOD_DELTA) {
            onShotMissed(shot);
            return;
        }

        boolean isPerfect = (delta <= PERFECT_DELTA);
        deflectedCount++;
        currentStreak++;
        if (isPerfect) perfectCount++;
        onShotDeflected(shot, isPerfect);
    }

    private void onShotDeflected(BarrageShot shot, boolean isPerfect) {
        Player player = context.getPlayer();
        boolean isGolden = (shot.type == ShotType.GOLDEN_SHIELD);
        Color burstColor = isGolden ? GOLD_BRIGHT : EMERALD_BRIGHT;

        this.flareTick = 16;
        this.flareColor = burstColor;

        this.playerLungeOffsetX = shot.playerFaceDir * (14.0 * SCALE);
        this.playerLungeOffsetY = shot.isClimaxFinisher ? (-16.0 * SCALE) : (-5.0 * SCALE);
        player.recordUltimateAfterimage();

        if (isGolden) {
            Audio.getInstance().getAudioPlayer().playBlockSound("Player");
            player.setUltimateAnimation(Anim.PARRY, 2);
        }
        else {
            Audio.getInstance().getAudioPlayer().playSlashSound();
            Anim slashAnim = shot.isClimaxFinisher ? Anim.AIR_ATTACK : ((shotIndex % 2 == 0) ? Anim.ATTACK_1 : Anim.ATTACK_2);
            player.setUltimateAnimation(slashAnim, 2);
        }

        EventBus.getInstance().publish(new HitStopEvent(shot.isClimaxFinisher ? 9 : (isPerfect ? 6 : 4)));
        context.getScreenEffectsManager().triggerShake(10, isPerfect ? 9.5 : 6.5);
        context.getScreenEffectsManager().triggerLightningStrobe(burstColor, isPerfect ? 140 : 95, false);

        double impactX = player.getHitBox().getCenterX() + shot.playerFaceDir * (14 * SCALE);
        double impactY = player.getHitBox().getCenterY() - (4 * SCALE);
        int sx = (int) impactX - context.getCamera().getXOffset();
        int sy = (int) impactY - context.getCamera().getYOffset();
        context.getScreenEffectsManager().triggerShockwave(sx, sy, scale(isPerfect ? 95 : 65), 16, burstColor);

        context.getEffectManager().spawnDustParticles(impactX, impactY, isPerfect ? 22 : 14, DustType.IMPACT_SPARK, shot.playerFaceDir, null);
        String streakTag = currentStreak >= 3 ? (" x" + currentStreak) : "";
        if (isPerfect) {
            context.getEffectManager().spawnDustParticles(impactX, impactY, 12, DustType.CRITICAL_HIT, -shot.playerFaceDir, null);
            context.getEffectManager().spawnDamageNumber("PERFECT!" + streakTag, impactX, player.getHitBox().y - 10 * SCALE, GOLD_BRIGHT);
        }
        else {
            context.getEffectManager().spawnDamageNumber("DEFLECT!" + streakTag, impactX, player.getHitBox().y - 10 * SCALE, EMERALD_BRIGHT);
        }

        double deflectAngle = Math.atan2(shot.originY - impactY, shot.originX - impactX) + (rand.nextDouble() - 0.5) * 0.55;
        double spd = 9.0 * SCALE;
        deflectedStreaks.add(new DeflectedStreak(impactX, impactY, Math.cos(deflectAngle) * spd, Math.sin(deflectAngle) * spd, burstColor));

        if (shotIndex >= shots.size() - 1) {
            setupCounterReturn(player, impactX, impactY);
        }
        else setupNextPause();
    }

    private void onShotMissed(BarrageShot shot) {
        Player player = context.getPlayer();
        currentStreak = 0;
        playerLungeOffsetX = -shot.playerFaceDir * (8.0 * SCALE);
        playerLungeOffsetY = 0;

        Audio.getInstance().getAudioPlayer().playHitSound();
        EventBus.getInstance().publish(new HitStopEvent(5));
        context.getScreenEffectsManager().triggerShake(12, 8.5);
        context.getScreenEffectsManager().triggerLightningStrobe(CRIMSON_MISS, 140, false);

        double px = player.getHitBox().getCenterX();
        double py = player.getHitBox().getCenterY();
        context.getEffectManager().spawnDustParticles(px, py, 16, DustType.PLAYER_HIT, -shot.playerFaceDir, player);
        player.applyStatusDamage(-7.0);
        player.setUltimateAnimation(Anim.HIT, 1);

        if (player.getCurrentHealth() <= 0) {
            finishBarrage(player, false);
            return;
        }

        if (shotIndex >= shots.size() - 1) {
            if (deflectedCount >= 3) setupCounterReturn(player, px, py);
            else setupDescend();
        }
        else setupNextPause();
    }

    private void setupNextPause() {
        this.state = State.SHOT_PAUSE;
        this.stateTick = 0;

        BarrageShot next = shots.get(shotIndex + 1);
        this.rStartX = roric.getHitBox().x;
        this.rStartY = roric.getHitBox().y;
        this.rEndX = next.originX - (roric.getHitBox().width * 0.5);
        this.rEndY = next.originY - (roric.getHitBox().height * 0.5);
    }

    private void setupCounterReturn(Player player, double startX, double startY) {
        this.state = State.COUNTER_RETURN;
        this.stateTick = 0;
        this.counterStartX = startX;
        this.counterStartY = startY;
        this.counterArrowX = startX;
        this.counterArrowY = startY;
        player.setUltimateAnimation(Anim.PARRY, 3);
        Audio.getInstance().getAudioPlayer().playSound(Sound.DASH);
    }

    private void setupDescend() {
        this.state = State.DESCEND;
        this.stateTick = 0;
        this.rStartX = roric.getHitBox().x;
        this.rStartY = roric.getHitBox().y;
        this.rEndX = arenaCenterX + (4.5 * TILES_SIZE) - (roric.getHitBox().width * 0.5);
        this.rEndY = arenaFloorY - roric.getHitBox().height - 1;
    }

    @Override
    public void update() {
        if (state == State.INACTIVE) {
            if (cooldownTicks > 0) cooldownTicks--;
            return;
        }

        Player player = context.getPlayer();
        if (player == null || player.getCurrentHealth() <= 0 || roric == null || !roric.isAlive()) {
            reset();
            return;
        }

        totalActiveTicks++;
        if (totalActiveTicks > MAX_TOTAL_TICKS) {
            finishBarrage(player, true);
            return;
        }

        try {
            roric.getPhaseManager().update();
            if (roric.getPhaseManager().getCurrentPhase() == RoricPhaseManager.RoricPhase.BRIDGE || roric.getPhaseManager().getCurrentPhase() == RoricPhaseManager.RoricPhase.VICTORY) {
                finishBarrage(player, false);
                return;
            }

            if (flareTick > 0) flareTick--;
            updateDeflectedStreaks();

            playerLungeOffsetX *= 0.80;
            playerLungeOffsetY *= 0.78;
            if (state != State.VAULT_LAUNCH) {
                player.getHitBox().x = pAnchorX + playerLungeOffsetX;
                player.getHitBox().y = pAnchorY + playerLungeOffsetY;
            }

            switch (state) {
                case VAULT_LAUNCH -> updateVaultLaunch(player);
                case BARRAGE_SHOT -> updateBarrageShot();
                case SHOT_PAUSE -> updateShotPause(player);
                case COUNTER_RETURN -> updateCounterReturn(player);
                case DESCEND -> updateDescend(player);
                default -> {}
            }

            player.updateDuringCinematic(state == State.VAULT_LAUNCH || Math.abs(playerLungeOffsetX) > 2.0 * SCALE);
            context.getCamera().update(player);
        } catch (Exception e) {
            Logger.getInstance().notify("RoricArrowBarrage error: " + e.getMessage(), Message.ERROR);
            reset();
        }
    }

    private void updateDeflectedStreaks() {
        for (int i = deflectedStreaks.size() - 1; i >= 0; i--) {
            DeflectedStreak ds = deflectedStreaks.get(i);
            ds.x += ds.vx;
            ds.y += ds.vy;
            ds.life -= 0.055f;
            if (ds.life <= 0.02f) deflectedStreaks.remove(i);
        }
    }

    private void updateVaultLaunch(Player player) {
        stateTick++;
        double t = Math.min(1.0, (double) stateTick / VAULT_TICKS);
        double eased = 1.0 - Math.pow(1.0 - t, 3);

        player.getHitBox().x = pStartX + (pAnchorX - pStartX) * eased;
        player.getHitBox().y = pStartY + (pAnchorY - pStartY) * eased;
        roric.getHitBox().x = rStartX + (rEndX - rStartX) * eased;
        roric.getHitBox().y = rStartY + (rEndY - rStartY) * eased;

        if (stateTick % 2 == 0) {
            context.getEffectManager().spawnDustParticles(roric.getHitBox().getCenterX(), roric.getHitBox().getCenterY(), 2, DustType.IMPACT_SPARK, 0, null);
        }

        if (stateTick >= VAULT_TICKS) {
            startShot(player, 0);
        }
    }

    private void startShot(Player player, int idx) {
        this.shotIndex = idx;
        this.state = State.BARRAGE_SHOT;
        this.stateTick = 0;
        this.chimePlayed = false;

        BarrageShot shot = shots.get(idx);
        player.setFacingDirection(shot.playerFaceDir);
        player.setUltimateAnimation(shot.type == ShotType.GOLDEN_SHIELD ? Anim.BLOCK : Anim.IDLE, 1);

        roric.getHitBox().x = shot.originX - (roric.getHitBox().width * 0.5);
        roric.getHitBox().y = shot.originY - (roric.getHitBox().height * 0.5);
        roric.setCinematicPose(Anim.SPELL_2, 6, shot.originX >= arenaCenterX ? Direction.LEFT : Direction.RIGHT, true);
    }

    private void updateBarrageShot() {
        stateTick++;
        BarrageShot shot = shots.get(shotIndex);
        double progress = (double) stateTick / shot.windowTicks;

        if (!chimePlayed && progress >= (1.0 - GOOD_DELTA)) {
            chimePlayed = true;
            Audio.getInstance().getAudioPlayer().playSound(Sound.BTN_CLICK);
        }

        double bob = Math.sin(stateTick * 0.18) * (2.5 * SCALE);
        roric.getHitBox().y = shot.originY - (roric.getHitBox().height * 0.5) + bob;
        if (stateTick > shot.windowTicks + (int) (shot.windowTicks * GOOD_DELTA)) {
            onShotMissed(shot);
        }
    }

    private void updateShotPause(Player player) {
        stateTick++;
        double t = Math.min(1.0, (double) stateTick / PAUSE_TICKS);
        double eased = 1.0 - Math.pow(1.0 - t, 2);

        roric.getHitBox().x = rStartX + (rEndX - rStartX) * eased;
        roric.getHitBox().y = rStartY + (rEndY - rStartY) * eased;
        roric.setCinematicPose(Anim.JUMP_FALL, 8, rEndX >= arenaCenterX ? Direction.LEFT : Direction.RIGHT, true);
        roric.getAfterimageTrail().record((int) roric.getHitBox().x, (int) roric.getHitBox().y, roric.getFlipSign(), Anim.JUMP_FALL.ordinal(), 8);

        if (stateTick % 2 == 0) {
            context.getEffectManager().spawnDustParticles(roric.getHitBox().getCenterX(), roric.getHitBox().getCenterY(), 2, DustType.IMPACT_SPARK, 0, null);
        }
        if (stateTick >= PAUSE_TICKS) startShot(player, shotIndex + 1);
    }

    private void updateCounterReturn(Player player) {
        stateTick++;
        double t = Math.min(1.0, (double) stateTick / COUNTER_TICKS);
        double eased = t * t;

        double targetX = roric.getHitBox().getCenterX();
        double targetY = roric.getHitBox().getCenterY();
        counterArrowX = counterStartX + (targetX - counterStartX) * eased;
        counterArrowY = counterStartY + (targetY - counterStartY) * eased;

        if (stateTick % 2 == 0) {
            context.getEffectManager().spawnDustParticles(counterArrowX, counterArrowY, 3, DustType.IMPACT_SPARK, 0, null);
        }

        if (stateTick >= COUNTER_TICKS) {
            roric.getAudioHandler().playNovaShatter();
            EventBus.getInstance().publish(new HitStopEvent(12));
            context.getScreenEffectsManager().triggerShake(24, 13.5);
            context.getScreenEffectsManager().triggerLightningStrobe(GOLD_BRIGHT, 195, true);

            int sx = (int) targetX - context.getCamera().getXOffset();
            int sy = (int) targetY - context.getCamera().getYOffset();
            context.getScreenEffectsManager().triggerShockwave(sx, sy, scale(165), 26, GOLD_BRIGHT);
            context.getScreenEffectsManager().triggerShockwave(sx, sy, scale(100), 18, EMERALD_BRIGHT);
            context.getEffectManager().spawnDustParticles(targetX, targetY, 28, DustType.CRITICAL_HIT, 0, null);

            double healAmount = Math.min(35.0, 12.0 + (deflectedCount * 2.5) + (perfectCount * 2.5));
            player.changeHealth(healAmount);
            player.changeStamina(35.0);
            player.getUltimateHandler().addCharge(20.0);

            setupDescend();
        }
    }

    private void updateDescend(Player player) {
        stateTick++;
        double t = Math.min(1.0, (double) stateTick / DESCEND_TICKS);
        double eased = 1.0 - Math.pow(1.0 - t, 2);

        roric.getHitBox().x = rStartX + (rEndX - rStartX) * eased;
        roric.getHitBox().y = rStartY + (rEndY - rStartY) * eased;
        roric.setCinematicPose(Anim.JUMP_FALL, 12, Direction.LEFT, true);

        if (stateTick >= DESCEND_TICKS) {
            finishBarrage(player, true);
        }
    }

    private void finishBarrage(Player player, boolean grantGraceCooldown) {
        player.getHitBox().x = pAnchorX;
        player.getHitBox().y = arenaFloorY - player.getHitBox().height - 1;
        player.setInAir(false);
        player.setAirSpeed(0);
        player.setUltimateAnimation(Anim.IDLE, 0);

        if (roric != null) {
            roric.getHitBox().y = arenaFloorY - roric.getHitBox().height - 1;
            roric.setInAir(false);
            roric.setInCombatSequence(false);
            roric.setAirSpeed(0);
            roric.setXSpeed(0);
            roric.setState(RoricState.IDLE);
            roric.setEnemyAction(Anim.IDLE);
            roric.setAttackCooldown(grantGraceCooldown ? 5.0 : 3.0);
        }

        context.getScreenEffectsManager().setLetterboxActive(false);
        if (roric == null || roric.getPhaseManager().getCurrentPhase() != RoricPhaseManager.RoricPhase.BRIDGE) {
            context.getLightManager().overrideAmbientDarkness(130);
        }

        this.state = State.INACTIVE;
        this.roric = null;
        this.shots.clear();
        this.deflectedStreaks.clear();
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (state == State.INACTIVE) return;

        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        renderLegendBanner(g2d);
        renderDeflectedStreaks(g2d, xLevelOffset, yLevelOffset);
        if (state == State.BARRAGE_SHOT && shotIndex < shots.size()) {
            renderIncomingBarrageShot(g2d, xLevelOffset, yLevelOffset);
        }
        else if (state == State.COUNTER_RETURN && roric != null) {
            renderCounterArrow(g2d, xLevelOffset, yLevelOffset);
        }

        if (flareTick > 0 && context.getPlayer() != null) {
            renderImpactStar(g2d, xLevelOffset, yLevelOffset);
        }

        g2d.dispose();
    }

    private void renderLegendBanner(Graphics2D g2d) {
        KeyboardController kc = Framework.getInstance().getKeyboardController();
        String attackKey = kc.getKeyName("Attack").toUpperCase();
        String shieldKey = kc.getKeyName("Shield").toUpperCase();

        String leftText = "[" + attackKey + "] SLASH EMERALD";
        String sepText = "   |   ";
        String rightText = "[" + shieldKey + "] SHIELD GOLD";

        g2d.setFont(UIButtonRenderer.getFont(10.5f * SCALE));
        FontMetrics fm = g2d.getFontMetrics();
        int totalW = fm.stringWidth(leftText + sepText + rightText);
        int x = (GAME_WIDTH - totalW) / 2;
        int y = scale(48);

        g2d.setColor(new Color(0, 0, 0, 185));
        g2d.drawString(leftText + sepText + rightText, x + 1, y + 1);

        g2d.setColor(EMERALD_BRIGHT);
        g2d.drawString(leftText, x, y);
        x += fm.stringWidth(leftText);

        g2d.setColor(new Color(210, 225, 225, 190));
        g2d.drawString(sepText, x, y);
        x += fm.stringWidth(sepText);

        g2d.setColor(GOLD_BRIGHT);
        g2d.drawString(rightText, x, y);

        int pipSize = scale(6);
        int pipGap = scale(5);
        int pipsTotalW = shots.size() * pipSize + (shots.size() - 1) * pipGap;
        int pipStartX = (GAME_WIDTH - pipsTotalW) / 2;
        int pipY = y + scale(10);

        for (int i = 0; i < shots.size(); i++) {
            BarrageShot s = shots.get(i);
            Color pipCol = (s.type == ShotType.GOLDEN_SHIELD) ? GOLD_BRIGHT : EMERALD_BRIGHT;
            int px = pipStartX + i * (pipSize + pipGap);
            if (i < shotIndex) {
                g2d.setColor(new Color(pipCol.getRed(), pipCol.getGreen(), pipCol.getBlue(), 230));
                g2d.fillOval(px, pipY, pipSize, pipSize);
            }
            else if (i == shotIndex && state == State.BARRAGE_SHOT) {
                g2d.setColor(Color.WHITE);
                g2d.fillOval(px - 1, pipY - 1, pipSize + 2, pipSize + 2);
            }
            else {
                g2d.setColor(new Color(pipCol.getRed(), pipCol.getGreen(), pipCol.getBlue(), 95));
                g2d.drawOval(px, pipY, pipSize, pipSize);
            }
        }
    }

    private void renderIncomingBarrageShot(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        BarrageShot shot = shots.get(shotIndex);
        Player player = context.getPlayer();
        boolean isGolden = (shot.type == ShotType.GOLDEN_SHIELD);
        Color accent = isGolden ? GOLD_BRIGHT : EMERALD_BRIGHT;

        double ox = shot.originX - xLevelOffset;
        double oy = shot.originY - yLevelOffset;
        double tx = player.getHitBox().getCenterX() + shot.playerFaceDir * (14 * SCALE) - xLevelOffset;
        double ty = player.getHitBox().getCenterY() - (4 * SCALE) - yLevelOffset;

        double progress = Math.min(1.25, (double) stateTick / shot.windowTicks);
        double delta = Math.abs(1.0 - progress);
        boolean inPerfect = delta <= PERFECT_DELTA;
        boolean inGood = delta <= GOOD_DELTA;

        g2d.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), inGood ? 190 : 105));
        g2d.setStroke(new BasicStroke((inGood ? 2.6f : 1.4f) * SCALE));
        g2d.drawLine((int) ox, (int) oy, (int) tx, (int) ty);

        double clamped = Math.max(0.0, Math.min(1.12, progress));
        double ax = ox + (tx - ox) * clamped;
        double ay = oy + (ty - oy) * clamped;
        double angle = Math.atan2(ty - oy, tx - ox);
        double arrowScale = shot.isClimaxFinisher ? 1.35 : 1.0;
        drawEnergyArrow(g2d, ax, ay, angle, (isGolden ? 34 : 26) * SCALE * arrowScale, (isGolden ? 4.8 : 3.4) * SCALE * arrowScale, accent);

        int baseR = scale(shot.isClimaxFinisher ? 22 : 17);
        double ringScale = Math.max(0.85, 2.35 - 1.35 * clamped);
        int approachR = (int) (baseR * ringScale);

        g2d.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), inGood ? 245 : 150));
        g2d.setStroke(new BasicStroke((inPerfect ? 3.0f : 1.8f) * SCALE));
        g2d.drawOval((int) tx - baseR, (int) ty - baseR, baseR * 2, baseR * 2);

        g2d.setColor(new Color(245, 255, 240, 235));
        g2d.setStroke(new BasicStroke(1.8f * SCALE));
        g2d.drawOval((int) tx - approachR, (int) ty - approachR, approachR * 2, approachR * 2);

        if (inGood) {
            double starR = (inPerfect ? 30.0 : 19.0) * SCALE;
            Path2D.Double star = buildFourPointStar(starR, starR * 0.16);
            AffineTransform old = g2d.getTransform();
            g2d.translate(tx, ty);
            g2d.rotate(Math.toRadians(inPerfect ? 45 : 22));
            g2d.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 225));
            g2d.fill(star);
            g2d.setColor(Color.WHITE);
            g2d.scale(0.65, 0.65);
            g2d.fill(star);
            g2d.setTransform(old);
        }

        KeyboardController kc = Framework.getInstance().getKeyboardController();
        String keyLabel = isGolden ? kc.getKeyName("Shield").toUpperCase() : kc.getKeyName("Attack").toUpperCase();
        String actionWord = shot.isClimaxFinisher ? "COUNTER " : "";
        String prompt = isGolden ? ("[" + keyLabel + "] " + actionWord + "SHIELD!") : ("[" + keyLabel + "] " + actionWord + "SLASH!");

        g2d.setFont(UIButtonRenderer.getFont((inPerfect ? 13.5f : 11.5f) * SCALE));
        FontMetrics fm = g2d.getFontMetrics();
        int px = (int) (player.getHitBox().getCenterX() - xLevelOffset) - fm.stringWidth(prompt) / 2;
        int py = (int) (player.getHitBox().y - yLevelOffset - 22 * SCALE);

        g2d.setColor(new Color(0, 0, 0, 220));
        g2d.drawString(prompt, px + 1, py + 1);
        g2d.setColor(inPerfect ? Color.WHITE : accent);
        g2d.drawString(prompt, px, py);
    }

    private void renderCounterArrow(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        double sx = counterArrowX - xLevelOffset;
        double sy = counterArrowY - yLevelOffset;
        double angle = Math.atan2(roric.getHitBox().getCenterY() - counterStartY, roric.getHitBox().getCenterX() - counterStartX);
        drawEnergyArrow(g2d, sx, sy, angle, 46 * SCALE, 6.5 * SCALE, GOLD_BRIGHT);
    }

    private void renderDeflectedStreaks(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        for (DeflectedStreak ds : deflectedStreaks) {
            double sx = ds.x - xLevelOffset;
            double sy = ds.y - yLevelOffset;
            double angle = Math.atan2(ds.vy, ds.vx);
            g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0.0f, ds.life)));
            drawEnergyArrow(g2d, sx, sy, angle, 26 * SCALE, 3.2 * SCALE, ds.color);
        }
        g2d.setComposite(AlphaComposite.SrcOver);
    }

    private void drawEnergyArrow(Graphics2D g2d, double tipX, double tipY, double angle, double length, double halfH, Color glowColor) {
        AffineTransform old = g2d.getTransform();
        g2d.translate(tipX, tipY);
        g2d.rotate(angle);

        Path2D.Double outer = new Path2D.Double();
        outer.moveTo(0, 0);
        outer.quadTo(-length * 0.35, -halfH, -length, 0);
        outer.quadTo(-length * 0.35, halfH, 0, 0);
        outer.closePath();

        g2d.setColor(new Color(glowColor.getRed(), glowColor.getGreen(), glowColor.getBlue(), 220));
        g2d.fill(outer);

        Path2D.Double core = new Path2D.Double();
        core.moveTo(0, 0);
        core.quadTo(-length * 0.35, -halfH * 0.42, -length * 0.85, 0);
        core.quadTo(-length * 0.35, halfH * 0.42, 0, 0);
        core.closePath();
        g2d.setColor(Color.WHITE);
        g2d.fill(core);

        g2d.setTransform(old);
    }

    private void renderImpactStar(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        float life = flareTick / 16.0f;
        Player player = context.getPlayer();
        int sx = (int) (player.getHitBox().getCenterX() - xLevelOffset);
        int sy = (int) (player.getHitBox().getCenterY() - yLevelOffset);
        double outerR = (38.0 * Math.sin(life * Math.PI * 0.75) + 8.0) * SCALE;

        AffineTransform old = g2d.getTransform();
        g2d.translate(sx, sy);
        g2d.rotate(Math.toRadians(20 + (1.0 - life) * 35));

        Path2D.Double star = buildFourPointStar(outerR, 4.0 * life * SCALE);
        g2d.setColor(new Color(flareColor.getRed(), flareColor.getGreen(), flareColor.getBlue(), Math.max(0, Math.min(255, (int) (life * 225)))));
        g2d.fill(star);
        g2d.setColor(new Color(255, 255, 255, Math.max(0, Math.min(255, (int) (life * 255)))));
        g2d.scale(0.6, 0.6);
        g2d.fill(star);

        g2d.setTransform(old);
    }

    private Path2D.Double buildFourPointStar(double outerR, double innerR) {
        Path2D.Double star = new Path2D.Double();
        for (int i = 0; i < 8; i++) {
            double a = i * (Math.PI / 4.0);
            double r = (i % 2 == 0) ? outerR : innerR;
            double px = Math.cos(a) * r;
            double py = Math.sin(a) * r;
            if (i == 0) star.moveTo(px, py);
            else star.lineTo(px, py);
        }
        star.closePath();
        return star;
    }

    @Override
    public boolean isActive() {
        return state != State.INACTIVE;
    }

    @Override
    public void reset() {
        if (state != State.INACTIVE && context != null) {
            context.getScreenEffectsManager().setLetterboxActive(false);
            context.getLightManager().releaseAmbientDarkness();
        }
        if (roric != null) roric.setInCombatSequence(false);
        this.state = State.INACTIVE;
        this.roric = null;
        this.cooldownTicks = 0;
        this.totalActiveTicks = 0;
        this.playerLungeOffsetX = 0;
        this.playerLungeOffsetY = 0;
        this.shots.clear();
        this.deflectedStreaks.clear();
        this.flareTick = 0;
    }

    @Override
    public boolean hidesHud() {
        return true;
    }

    @Override
    public boolean freezesWorldVisuals() {
        return true;
    }
}