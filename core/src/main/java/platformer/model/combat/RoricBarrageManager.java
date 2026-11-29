package platformer.model.combat;

import platformer.animation.Anim;
import platformer.audio.Audio;
import platformer.audio.types.Sound;
import platformer.controller.KeyboardController;
import platformer.core.Framework;
import platformer.core.GameContext;
import platformer.debug.logger.Logger;
import platformer.debug.logger.Message;
import platformer.event.EventBus;
import platformer.event.events.effects.HitStopEvent;
import platformer.model.effects.particles.DustType;
import platformer.model.entities.Cooldown;
import platformer.model.entities.Direction;
import platformer.model.entities.enemies.boss.Roric;
import platformer.model.entities.enemies.boss.roric.RoricPhaseManager;
import platformer.model.entities.enemies.boss.roric.RoricState;
import platformer.model.entities.player.Player;
import platformer.model.entities.player.PlayerAction;
import platformer.physics.CollisionDetector;
import platformer.ui.buttons.UIButtonRenderer;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

import static platformer.constants.Constants.*;

/**
 * Dual-mode interactive minigame manager for the Roric boss fight:
 * 1. EMERALD ARROW BARRAGE (Parry-Activated via tryStartBarrage):
 *    Fast, accelerating 6-shot arrow deflection duel with randomized order, kinetic player micro-lunges with afterimages, progress pips, and Counter-Return finisher.
 * <p>
 * 2. TEMPEST GALE TETHER (Auto-Activated in Phases 1 & 2 via tryStartGaleTether):
 *    Real-time wind tug-of-war where the player runs against a headwind, jumps low Emerald Gale-Blades, slashes Golden Wind-Cores to surge forward, and shatters Roric's Spirit-Tether up close!
 */
public class RoricBarrageManager {

    private enum State {
        INACTIVE,
        // Minigame 1: Emerald Arrow Barrage states
        VAULT_LAUNCH,
        BARRAGE_SHOT,
        SHOT_PAUSE,
        COUNTER_RETURN,
        DESCEND,
        // Minigame 2: Tempest Gale Tether states
        TETHER_INTRO,
        TETHER_TUG_OF_WAR,
        TETHER_FINISHER
    }

    private enum ShotType {
        EMERALD_SLASH,
        GOLDEN_SHIELD
    }

    private static class BarrageShot {
        final ShotType type;
        final double originX, originY;
        final int windowTicks;
        final int playerFaceDir;
        final boolean isClimaxFinisher;

        BarrageShot(ShotType type, double originX, double originY, int windowTicks, int playerFaceDir, boolean isClimaxFinisher) {
            this.type = type;
            this.originX = originX;
            this.originY = originY;
            this.windowTicks = windowTicks;
            this.playerFaceDir = playerFaceDir;
            this.isClimaxFinisher = isClimaxFinisher;
        }
    }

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

    private enum WaveType {
        LOW_EMERALD_BLADE,
        MID_GOLDEN_CORE
    }

    private static class GaleWave {
        final WaveType type;
        double x, y;
        final double vx;
        final Rectangle2D.Double hitBox;
        double spinAngle = 0.0;

        GaleWave(WaveType type, double x, double y, double vx, double w, double h) {
            this.type = type;
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.hitBox = new Rectangle2D.Double(x - w * 0.5, y - h * 0.5, w, h);
        }

        void update() {
            x += vx;
            spinAngle += 0.16;
            hitBox.x = x - hitBox.width * 0.5;
            hitBox.y = y - hitBox.height * 0.5;
        }
    }

    // Minigame 1 (Emerald Arrow Barrage)
    private static final int VAULT_TICKS = 16;
    private static final int PAUSE_TICKS = 10;
    private static final int COUNTER_TICKS = 18;
    private static final int DESCEND_TICKS = 14;
    private static final double PERFECT_DELTA = 0.24;
    private static final double GOOD_DELTA = 0.48;

    // Minigame 2 (Tempest Gale Tether)
    private static final int TETHER_INTRO_TICKS = 34;
    private static final int TETHER_MAX_TICKS = 1500;
    private static final int TETHER_FINISHER_TICKS = 26;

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

    // Shared Arena coordinates
    private double arenaCenterX, arenaFloorY, skyAnchorY;
    private double rStartX, rStartY, rEndX, rEndY;
    private double pStartX, pStartY, pAnchorX, pAnchorY;

    // Minigame 1: Emerald Arrow Barrage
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

    // Minigame 2: Tempest Gale Tether
    private int roricSide = 1;
    private double roricAnchorX;
    private double hazardWallX;
    private double breakZoneRadius;
    private double surgeBoostVx = 0.0;
    private int hazardHitCooldown = 0;
    private int spawnTimer = 0;
    private int waveCount = 0;
    private double vortexAngle = 0.0;
    private final List<GaleWave> activeWaves = new ArrayList<>();

    public void wire(GameContext context) {
        this.context = context;
    }

    // Minigame 1
    public boolean tryStartBarrage(Roric targetRoric) {
        if (context == null || state != State.INACTIVE || cooldownTicks > 0 || targetRoric == null || !targetRoric.isAlive()) {
            return false;
        }
        Player player = context.getPlayer();
        if (player == null || player.getCurrentHealth() <= 0) return false;
        if (player.getUltimateHandler() != null && player.getUltimateHandler().isActive()) return false;
        if (!hasSafeMusicalRunway(targetRoric, false)) return false;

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

    // Minigame 2
    public boolean tryStartGaleTether(Roric targetRoric) {
        if (context == null || state != State.INACTIVE || targetRoric == null || !targetRoric.isAlive()) {
            return false;
        }
        Player player = context.getPlayer();
        if (player == null || player.getCurrentHealth() <= 0) return false;
        if (player.getUltimateHandler() != null && player.getUltimateHandler().isActive()) return false;
        if (!hasSafeMusicalRunway(targetRoric, true)) return false;

        this.roric = targetRoric;
        this.cooldownTicks = COOLDOWN_TICKS;
        this.totalActiveTicks = 0;
        this.state = State.TETHER_INTRO;
        this.stateTick = 0;
        this.surgeBoostVx = 0.0;
        this.hazardHitCooldown = 0;
        this.spawnTimer = 30;
        this.waveCount = 0;
        this.activeWaves.clear();

        int[][] lvlData = context.getLevelManager().getCurrentLevel().getLvlData();
        double arenaW = lvlData.length * TILES_SIZE;
        this.arenaCenterX = arenaW * 0.5;
        this.arenaFloorY = CollisionDetector.getGroundY(arenaCenterX, Math.min(player.getHitBox().y, 5.0 * TILES_SIZE), lvlData);

        this.roricSide = (player.getHitBox().getCenterX() <= arenaW * 0.52) ? 1 : -1;
        if (roricSide == 1) {
            this.roricAnchorX = (lvlData.length - 4.2) * TILES_SIZE;
            this.hazardWallX = 2.2 * TILES_SIZE;
        }
        else {
            this.roricAnchorX = 3.8 * TILES_SIZE;
            this.hazardWallX = (lvlData.length - 2.2) * TILES_SIZE;
        }
        this.breakZoneRadius = 3.6 * TILES_SIZE;

        double startPlayerX = roricAnchorX - (roricSide * 10.5 * TILES_SIZE);
        startPlayerX = Math.max(5.5 * TILES_SIZE, Math.min((lvlData.length - 6.5) * TILES_SIZE, startPlayerX));
        player.getHitBox().x = startPlayerX;
        player.getHitBox().y = arenaFloorY - player.getHitBox().height - 1;
        player.setInAir(false);
        player.setAirSpeed(0);
        player.setFacingDirection(roricSide);

        Direction roricFace = (roricSide == 1) ? Direction.LEFT : Direction.RIGHT;
        roric.getAttackHandler().interruptAndIdle();
        roric.setVisible(true);
        roric.getHitBox().x = roricAnchorX - (roric.getHitBox().width * 0.5);
        roric.getHitBox().y = arenaFloorY - roric.getHitBox().height - 1;
        roric.setInAir(false);
        roric.setAirSpeed(0);
        roric.setXSpeed(0);
        roric.setCinematicPose(Anim.ATTACK_2, 7, roricFace, false);

        context.getProjectileManager().reset();
        context.getSpellManager().reset();
        context.getLightManager().overrideAmbientDarkness(175);
        context.getRainManager().setStormIntensity(2.85);
        context.getScreenEffectsManager().triggerShake(14, 8.5);
        context.getScreenEffectsManager().triggerLightningStrobe(EMERALD_BRIGHT, 135, false);

        Audio.getInstance().getAudioPlayer().playSound(Sound.ANITA_WIND_SPELL);
        Audio.getInstance().getAudioPlayer().playSound(Sound.LANCER_CHARGE);
        return true;
    }

    private boolean hasSafeMusicalRunway(Roric targetRoric, boolean onlyPhase1And2) {
        RoricPhaseManager.RoricPhase phase = targetRoric.getPhaseManager().getCurrentPhase();
        if (onlyPhase1And2 && phase != RoricPhaseManager.RoricPhase.INTRO && phase != RoricPhaseManager.RoricPhase.ASSAULT) {
            return false;
        }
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

    public boolean isPlayerFreeMovementActive() {
        return state == State.TETHER_INTRO || state == State.TETHER_TUG_OF_WAR;
    }

    private boolean isGaleTetherMode() {
        return state == State.TETHER_INTRO || state == State.TETHER_TUG_OF_WAR || state == State.TETHER_FINISHER;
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

    public boolean handleAttackInput() {
        if (state == State.BARRAGE_SHOT) {
            evaluatePlayerInput(ShotType.EMERALD_SLASH);
            return true;
        }
        if (state == State.TETHER_TUG_OF_WAR) {
            Player player = context.getPlayer();
            if (isPlayerInBreakZone()) {
                startTetherFinisher();
                return true;
            }
            if (player != null) {
                player.setFacingDirection(roricSide);
                player.performAttack();
                trySlashNearbyGoldenCore(player);
            }
            return true;
        }
        return false;
    }

    public boolean handleShieldInput() {
        if (state == State.BARRAGE_SHOT) {
            evaluatePlayerInput(ShotType.GOLDEN_SHIELD);
            return true;
        }
        return false;
    }

    private void trySlashNearbyGoldenCore(Player player) {
        double px = player.getHitBox().getCenterX(), py = player.getHitBox().getCenterY();
        double reachX = 2.6 * TILES_SIZE, reachY = 2.2 * TILES_SIZE;

        Iterator<GaleWave> it = activeWaves.iterator();
        while (it.hasNext()) {
            GaleWave w = it.next();
            if (w.type == WaveType.MID_GOLDEN_CORE) {
                if (Math.abs(w.x - px) <= reachX && Math.abs(w.y - py) <= reachY) {
                    onGoldenCoreSlashed(player, w);
                    it.remove();
                    return;
                }
            }
        }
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
        else {
            setupNextPause();
        }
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
            if (deflectedCount >= 3) {
                setupCounterReturn(player, px, py);
            }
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

            if (isGaleTetherMode()) {
                updateGaleTetherMode(player);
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
            Logger.getInstance().notify("RoricBarrageManager error: " + e.getMessage(), Message.ERROR);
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
            Audio.getInstance().getAudioPlayer().playSound(Sound.LIGHTNING_1);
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

    // Minigame 2 Update
    private void updateGaleTetherMode(Player player) {
        vortexAngle += 0.14;
        if (hazardHitCooldown > 0) hazardHitCooldown--;
        Direction roricFace = (roricSide == 1) ? Direction.LEFT : Direction.RIGHT;

        switch (state) {
            case TETHER_INTRO -> {
                stateTick++;
                roric.setCinematicPose(Anim.ATTACK_2, 7, roricFace, false);
                if (stateTick >= TETHER_INTRO_TICKS) {
                    state = State.TETHER_TUG_OF_WAR;
                    stateTick = 0;
                    Audio.getInstance().getAudioPlayer().playSound(Sound.ARROW);
                }
            }
            case TETHER_TUG_OF_WAR -> updateTetherTugOfWar(player, roricFace);
            case TETHER_FINISHER -> updateTetherFinisher(player, roricFace);
            default -> {}
        }
        context.getCamera().update(player);
    }

    private void updateTetherTugOfWar(Player player, Direction roricFace) {
        stateTick++;

        // Hurricane Pull!
        boolean isPhase2 = (roric.getPhaseManager().getCurrentPhase() == RoricPhaseManager.RoricPhase.ASSAULT);
        double basePull = (isPhase2 ? 0.92 : 0.82) * SCALE;

        Rectangle2D.Double pBox = player.getHitBox();
        double distToHazard = Math.abs(pBox.getCenterX() - hazardWallX);
        double suctionBonus = Math.max(0.0, 1.0 - (distToHazard / (9.0 * TILES_SIZE))) * (0.28 * SCALE);
        double windPushSpeed = basePull + suctionBonus;

        if (player.checkAction(PlayerAction.DASH) || Math.abs(surgeBoostVx) > 0.45 * SCALE) {
            windPushSpeed = 0.0;
        }
        else if (player.isInAir()) windPushSpeed *= 0.72;

        double netPushX = (-roricSide * windPushSpeed) + surgeBoostVx;
        surgeBoostVx *= 0.89;
        if (Math.abs(surgeBoostVx) < 0.08) surgeBoostVx = 0.0;

        int[][] lvlData = context.getLevelManager().getCurrentLevel().getLvlData();
        if (CollisionDetector.canMoveHere(pBox.x + netPushX, pBox.y, pBox.width, pBox.height, lvlData)) {
            pBox.x += netPushX;
        }

        if (isPlayerInBreakZone() && (player.checkAction(PlayerAction.DASH) || player.checkAction(PlayerAction.ATTACK) || Math.abs(surgeBoostVx) > 0.5 * SCALE)) {
            startTetherFinisher();
            return;
        }

        if (distToHazard <= 1.55 * TILES_SIZE && hazardHitCooldown == 0) {
            hazardHitCooldown = 55;
            Audio.getInstance().getAudioPlayer().playHitSound();
            context.getScreenEffectsManager().triggerShake(14, 9.0);
            context.getScreenEffectsManager().triggerLightningStrobe(EMERALD_BRIGHT, 135, false);
            if (player.getCurrentHealth() > 10) {
                player.applyStatusDamage(-7.0);
            }
            this.surgeBoostVx = roricSide * (4.4 * SCALE);
            context.getEffectManager().spawnDustParticles(pBox.getCenterX(), pBox.getCenterY(), 18, DustType.RORIC_TELEPORT_IN, roricSide, player);
        }

        int cycleLength = isPhase2 ? 98 : 112;
        spawnTimer--;
        int elapsedInCycle = cycleLength - Math.max(0, spawnTimer);
        int bowFrame;
        if (elapsedInCycle < 50) bowFrame = 3 + (elapsedInCycle * 5) / 50;
        else if (elapsedInCycle < 70) bowFrame = (stateTick / 6) % 2 == 0 ? 7 : 8;
        else bowFrame = Math.min(13, 9 + ((elapsedInCycle - 70) * 5) / Math.max(1, cycleLength - 70));
        roric.setCinematicPose(Anim.ATTACK_2, bowFrame, roricFace, false);

        if (spawnTimer <= 0) {
            spawnGaleObstacle(isPhase2);
            roric.setCinematicPose(Anim.ATTACK_2, 9, roricFace, false);
            spawnTimer = cycleLength;
        }

        updateGaleWaves(player);
        if (stateTick >= TETHER_MAX_TICKS) {
            finishBarrage(player, true);
        }
    }

    private void spawnGaleObstacle(boolean isPhase2) {
        double spawnX = roricAnchorX - (roricSide * 1.2 * TILES_SIZE);
        double speed = (isPhase2 ? 1.95 : 1.75) * SCALE;
        double vx = -roricSide * speed;

        WaveType type = (waveCount % 2 == 0) ? WaveType.MID_GOLDEN_CORE : WaveType.LOW_EMERALD_BLADE;
        waveCount++;

        roric.getAudioHandler().playArrowShot();
        if (type == WaveType.LOW_EMERALD_BLADE) {
            activeWaves.add(new GaleWave(type, spawnX, arenaFloorY - (13 * SCALE), vx, 20 * SCALE, 20 * SCALE));
        }
        else {
            activeWaves.add(new GaleWave(type, spawnX, arenaFloorY - (28 * SCALE), vx * 0.88, 28 * SCALE, 28 * SCALE));
        }
    }

    private void updateGaleWaves(Player player) {
        Rectangle2D.Double pBox = player.getHitBox();
        boolean playerSlashing = player.checkAction(PlayerAction.ATTACK) || player.checkAction(PlayerAction.DASH);

        Iterator<GaleWave> it = activeWaves.iterator();
        while (it.hasNext()) {
            GaleWave w = it.next();
            w.update();

            if ((roricSide == 1 && w.x < hazardWallX - TILES_SIZE) || (roricSide == -1 && w.x > hazardWallX + TILES_SIZE)) {
                it.remove();
                continue;
            }

            if (w.type == WaveType.MID_GOLDEN_CORE && playerSlashing) {
                if (Math.abs(w.x - pBox.getCenterX()) <= 2.4 * TILES_SIZE && Math.abs(w.y - pBox.getCenterY()) <= 2.0 * TILES_SIZE) {
                    onGoldenCoreSlashed(player, w);
                    it.remove();
                    continue;
                }
            }

            if (w.hitBox.intersects(pBox)) {
                if (w.type == WaveType.MID_GOLDEN_CORE) {
                    context.getEffectManager().spawnDustParticles(w.x, w.y, 6, DustType.IMPACT_SPARK, 0, null);
                    it.remove();
                    continue;
                }

                if (player.checkAction(PlayerAction.DASH)) continue;

                Audio.getInstance().getAudioPlayer().playHitSound();
                context.getScreenEffectsManager().triggerShake(8, 5.0);
                player.applyStatusDamage(-6.0);
                this.surgeBoostVx = -roricSide * (1.8 * SCALE);
                context.getEffectManager().spawnDustParticles(w.x, w.y, 12, DustType.PLAYER_HIT, -roricSide, player);
                it.remove();
            }
        }
    }

    private void onGoldenCoreSlashed(Player player, GaleWave core) {
        Audio.getInstance().getAudioPlayer().playBlockSound("Player");
        EventBus.getInstance().publish(new HitStopEvent(6));

        int sx = (int) core.x - context.getCamera().getXOffset();
        int sy = (int) core.y - context.getCamera().getYOffset();
        context.getScreenEffectsManager().triggerShockwave(sx, sy, scale(75), 16, GOLD_BRIGHT);
        context.getScreenEffectsManager().triggerLightningStrobe(GOLD_BRIGHT, 110, false);
        context.getEffectManager().spawnDustParticles(core.x, core.y, 18, DustType.CRITICAL_HIT, roricSide, null);

        this.surgeBoostVx = roricSide * (5.8 * SCALE);
        player.recordUltimateAfterimage();
        player.getCooldown()[Cooldown.DASH.ordinal()] = 0;
        player.changeStamina(15.0);
        context.getEffectManager().spawnDamageNumber("GALE SURGE!", core.x, player.getHitBox().y - 10 * SCALE, GOLD_BRIGHT);
    }

    private boolean isPlayerInBreakZone() {
        Player player = context.getPlayer();
        if (player == null || roric == null) return false;
        return Math.abs(player.getHitBox().getCenterX() - roricAnchorX) <= breakZoneRadius;
    }

    private void startTetherFinisher() {
        Player player = context.getPlayer();
        this.state = State.TETHER_FINISHER;
        this.stateTick = 0;
        this.activeWaves.clear();

        this.pStartX = player.getHitBox().x;
        this.pStartY = player.getHitBox().y;
        this.pAnchorX = roricAnchorX - (roricSide * 1.1 * TILES_SIZE) - (player.getHitBox().width * 0.5);
        this.pAnchorY = arenaFloorY - player.getHitBox().height - 1;

        player.setFacingDirection(roricSide);
        player.setUltimateAnimation(Anim.AIR_ATTACK, 2);
        Audio.getInstance().getAudioPlayer().playSound(Sound.DASH);
        Audio.getInstance().getAudioPlayer().playSlashSound();
    }

    private void updateTetherFinisher(Player player, Direction roricFace) {
        stateTick++;
        double t = Math.min(1.0, (double) stateTick / TETHER_FINISHER_TICKS);
        double eased = 1.0 - Math.pow(1.0 - t, 3);

        player.getHitBox().x = pStartX + (pAnchorX - pStartX) * eased;
        player.getHitBox().y = pStartY + (pAnchorY - pStartY) * eased;
        player.recordUltimateAfterimage();

        if (stateTick == 12) {
            Audio.getInstance().getAudioPlayer().playSound(Sound.LIGHTNING_1);
            Audio.getInstance().getAudioPlayer().playBlockSound("Player");
            EventBus.getInstance().publish(new HitStopEvent(12));
            context.getScreenEffectsManager().triggerShake(24, 13.5);
            context.getScreenEffectsManager().triggerLightningStrobe(GOLD_BRIGHT, 195, true);

            int sx = (int) roric.getHitBox().getCenterX() - context.getCamera().getXOffset();
            int sy = (int) roric.getHitBox().getCenterY() - context.getCamera().getYOffset();
            context.getScreenEffectsManager().triggerShockwave(sx, sy, scale(170), 26, GOLD_BRIGHT);
            context.getScreenEffectsManager().triggerShockwave(sx, sy, scale(105), 18, EMERALD_BRIGHT);
            context.getEffectManager().spawnDustParticles(roric.getHitBox().getCenterX(), roric.getHitBox().getCenterY(), 28, DustType.CRITICAL_HIT, roricSide, null);
            context.getEffectManager().spawnDamageNumber("TETHER SHATTERED!", roric.getHitBox().getCenterX(), roric.getHitBox().y - 12 * SCALE, GOLD_BRIGHT);

            roric.setCinematicPose(Anim.JUMP_FALL, 11, roricFace, false);
            player.changeHealth(20.0);
            player.changeStamina(35.0);
            player.getUltimateHandler().addCharge(25.0);
        }

        if (stateTick >= TETHER_FINISHER_TICKS) finishBarrage(player, true);
    }

    private void finishBarrage(Player player, boolean grantGraceCooldown) {
        if (!isGaleTetherMode()) {
            player.getHitBox().x = pAnchorX;
        }
        player.getHitBox().y = arenaFloorY - player.getHitBox().height - 1;
        player.setInAir(false);
        player.setAirSpeed(0);
        player.setUltimateAnimation(Anim.IDLE, 0);

        if (roric != null) {
            roric.getHitBox().y = arenaFloorY - roric.getHitBox().height - 1;
            roric.setInAir(false);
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
        this.activeWaves.clear();
        this.surgeBoostVx = 0;
    }

    // Render
    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (state == State.INACTIVE) return;

        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        if (isGaleTetherMode() && roric != null) {
            renderBriarVortexWall(g2d, xLevelOffset, yLevelOffset);
            renderSpiritTetherChain(g2d, xLevelOffset, yLevelOffset);
            renderBreakZoneRing(g2d, xLevelOffset, yLevelOffset);
            renderGaleWaves(g2d, xLevelOffset, yLevelOffset);
            renderTetherBannerAndPrompts(g2d, xLevelOffset, yLevelOffset);
            g2d.dispose();
            return;
        }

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

    private void renderBriarVortexWall(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        int vx = (int) (hazardWallX - xLevelOffset);
        int floorY = (int) (arenaFloorY - yLevelOffset);
        int tornadoH = Math.max(floorY + scale(20), scale(340));
        int auraW = scale(180);
        RadialGradientPaint stormAura = new RadialGradientPaint(
                new Point2D.Float(vx, floorY - tornadoH * 0.42f), auraW,
                new float[]{0.0f, 0.45f, 1.0f},
                new Color[]{new Color(4, 26, 22, 225), new Color(16, 95, 72, 130), new Color(0, 0, 0, 0)}
        );
        g2d.setPaint(stormAura);
        g2d.fillOval(vx - auraW, (int) (floorY - tornadoH * 0.42f - auraW), auraW * 2, auraW * 2);

        fillVolumetricFunnel(g2d, vx, floorY, tornadoH, 34.0 * SCALE, 108.0 * SCALE, 10.0 * SCALE, 1.0, new Color(8, 36, 30, 210));
        fillVolumetricFunnel(g2d, vx, floorY, tornadoH, 24.0 * SCALE, 76.0 * SCALE, 13.0 * SCALE, 1.35, new Color(20, 110, 82, 175));
        fillVolumetricFunnel(g2d, vx, floorY, tornadoH, 13.0 * SCALE, 44.0 * SCALE, 9.0 * SCALE, 1.75, new Color(75, 225, 155, 145));
        fillVolumetricFunnel(g2d, vx, floorY, tornadoH, 5.5 * SCALE, 18.0 * SCALE, 6.0 * SCALE, 2.10, new Color(215, 255, 235, 165));

        int shears = 14;
        for (int i = 0; i < shears; i++) {
            double normY = ((double) i / shears + (vortexAngle * 0.045)) % 1.0;
            double y = floorY - normY * tornadoH;
            double halfW = (24.0 + Math.pow(normY, 1.25) * 72.0) * SCALE;
            double sway = Math.sin(vortexAngle * 1.9 - normY * 5.2) * (11.0 * SCALE);
            double cx = vx + sway;
            Path2D.Double band = new Path2D.Double();
            double tilt = 9.0 * SCALE;
            double thickness = (3.5 + normY * 3.5) * SCALE;
            band.moveTo(cx - halfW * 0.92, y + tilt * 0.4);
            band.quadTo(cx, y - tilt, cx + halfW * 0.92, y - tilt * 0.35);
            band.quadTo(cx, y - tilt + thickness, cx - halfW * 0.92, y + tilt * 0.4);
            band.closePath();

            int alpha = (int) (Math.sin(normY * Math.PI) * 190);
            if (alpha > 8) {
                g2d.setColor((i % 2 == 0) ? new Color(120, 255, 190, alpha) : new Color(230, 255, 240, Math.min(255, alpha)));
                g2d.fill(band);
            }
        }

        if ((stateTick / 4) % 3 == 0) {
            Path2D.Double bolt = new Path2D.Double();
            int segs = 12;
            for (int k = 0; k <= segs; k++) {
                double t = (double) k / segs;
                double by = floorY - t * tornadoH;
                double j1 = Math.sin(vortexAngle * 8.5 + k * 2.7);
                double j2 = Math.cos(vortexAngle * 5.3 - k * 4.9);
                double jitter = (k == 0 || k == segs) ? 0 : ((j1 * 0.65 + j2 * 0.35) * (16.0 + t * 20.0) * SCALE);
                double bx = vx + jitter;
                if (k == 0) bolt.moveTo(bx, by);
                else bolt.lineTo(bx, by);
            }
            g2d.setColor(new Color(110, 255, 185, 155));
            g2d.setStroke(new BasicStroke(2.8f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2d.draw(bolt);
            g2d.setColor(new Color(245, 255, 250, 230));
            g2d.setStroke(new BasicStroke(1.1f * SCALE));
            g2d.draw(bolt);
        }

        Shape oldClip = g2d.getClip();
        g2d.clipRect(0, 0, GAME_WIDTH, floorY + scale(2));

        int crestR = scale(52);
        RadialGradientPaint groundGlow = new RadialGradientPaint(
                new Point2D.Float(vx, floorY), crestR,
                new float[]{0.0f, 0.45f, 1.0f},
                new Color[]{new Color(145, 255, 200, 145), new Color(25, 130, 95, 70), new Color(10, 40, 32, 0)}
        );
        g2d.setPaint(groundGlow);
        g2d.fillOval(vx - crestR, floorY - crestR, crestR * 2, crestR * 2);

        for (int p = 0; p < 6; p++) {
            double side = (p % 2 == 0) ? -1.0 : 1.0;
            double cycle = ((p / 6.0) + (vortexAngle * 0.16)) % 1.0;
            double px = vx + side * (10.0 + cycle * 38.0) * SCALE;
            double py = floorY - Math.sin(cycle * Math.PI) * (12.0 * SCALE);
            int puffR = Math.max(4, (int) ((14.0 - cycle * 8.0) * SCALE));
            int alpha = (int) (Math.sin(cycle * Math.PI) * 125);
            if (alpha > 6) {
                RadialGradientPaint wisp = new RadialGradientPaint(
                        new Point2D.Float((float) px, (float) py), puffR,
                        new float[]{0.0f, 1.0f},
                        new Color[]{new Color(130, 255, 195, alpha), new Color(20, 110, 80, 0)}
                );
                g2d.setPaint(wisp);
                g2d.fillOval((int) (px - puffR), (int) (py - puffR), puffR * 2, puffR * 2);
            }
        }
        g2d.setClip(oldClip);
        g2d.setStroke(new BasicStroke(1.6f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int w = 0; w < 9; w++) {
            double progress = ((w / 9.0) + (vortexAngle * 0.14)) % 1.0;
            double distFromVortex = (1.0 - progress) * (240.0 * SCALE);
            double sx = vx + (roricSide * distFromVortex);
            double sy = floorY - scale(14 + (w * 24) % 160) + Math.sin(progress * Math.PI * 2.0 + w) * scale(8);
            double streakLen = (26.0 + progress * 24.0) * SCALE;
            int alpha = (int) (Math.sin(progress * Math.PI) * 165);
            if (alpha > 10) {
                g2d.setColor(new Color(145, 255, 205, alpha));
                g2d.drawLine((int) sx, (int) sy, (int) (sx + roricSide * streakLen), (int) sy);
            }
        }
    }

    /**
     * Fills a solid, organically swaying tornado funnel polygon from floorY up to the top of the screen.
     */
    private void fillVolumetricFunnel(Graphics2D g2d, int vx, int floorY, int tornadoH, double baseHalfW, double topHalfW, double swayAmp, double speedMult, Color color) {
        int steps = 18;
        double[] leftX = new double[steps + 1];
        double[] rightX = new double[steps + 1];
        double[] ys = new double[steps + 1];

        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            ys[i] = floorY - t * tornadoH;
            double flare = baseHalfW + Math.pow(t, 1.32) * (topHalfW - baseHalfW);
            double edgeWave = Math.sin(vortexAngle * 2.1 * speedMult - t * 6.5) * (4.5 * SCALE);
            double centerSway = Math.sin(vortexAngle * 1.5 * speedMult - t * 4.2) * swayAmp * (0.25 + 0.75 * t);
            leftX[i] = vx + centerSway - flare - edgeWave;
            rightX[i] = vx + centerSway + flare - edgeWave * 0.6;
        }

        Path2D.Double poly = new Path2D.Double();
        poly.moveTo(leftX[0], ys[0]);
        for (int i = 1; i <= steps; i++) {
            poly.lineTo(leftX[i], ys[i]);
        }
        for (int i = steps; i >= 0; i--) {
            poly.lineTo(rightX[i], ys[i]);
        }
        poly.closePath();

        g2d.setColor(color);
        g2d.fill(poly);
    }

    private void renderSpiritTetherChain(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        Player player = context.getPlayer();
        if (player == null) return;

        double px = player.getHitBox().getCenterX() - xLevelOffset;
        double py = player.getHitBox().getCenterY() - yLevelOffset;
        double rx = roric.getHitBox().getCenterX() - xLevelOffset;
        double ry = roric.getHitBox().getCenterY() - yLevelOffset;

        boolean inZone = isPlayerInBreakZone();
        Color chainCol = inZone ? GOLD_BRIGHT : EMERALD_BRIGHT;

        Path2D.Double waveChain = new Path2D.Double();
        waveChain.moveTo(px, py);
        int segments = 18;
        for (int i = 1; i <= segments; i++) {
            double t = (double) i / segments;
            double cx = px + (rx - px) * t;
            double cy = py + (ry - py) * t + Math.sin(t * Math.PI * 5.0 - vortexAngle * 2.5) * (4.5 * SCALE * Math.sin(t * Math.PI));
            waveChain.lineTo(cx, cy);
        }

        g2d.setColor(new Color(chainCol.getRed(), chainCol.getGreen(), chainCol.getBlue(), 130));
        g2d.setStroke(new BasicStroke(3.2f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2d.draw(waveChain);

        g2d.setColor(new Color(255, 255, 240, 220));
        g2d.setStroke(new BasicStroke(1.2f * SCALE));
        g2d.draw(waveChain);
    }

    private void renderBreakZoneRing(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        int rx = (int) (roricAnchorX - xLevelOffset);
        int floorY = (int) (arenaFloorY - yLevelOffset);
        int rad = (int) breakZoneRadius;
        boolean inZone = isPlayerInBreakZone();

        Color zoneCol = inZone ? GOLD_BRIGHT : EMERALD_BRIGHT;
        int alpha = inZone ? 190 : 95;

        g2d.setColor(new Color(zoneCol.getRed(), zoneCol.getGreen(), zoneCol.getBlue(), alpha));
        g2d.setStroke(new BasicStroke((inZone ? 2.6f : 1.5f) * SCALE));
        g2d.drawArc(rx - rad, floorY - scale(36), rad * 2, scale(72), 0, 180);

        g2d.setColor(new Color(zoneCol.getRed(), zoneCol.getGreen(), zoneCol.getBlue(), alpha / 3));
        g2d.fillRect(rx - rad, floorY - scale(4), rad * 2, scale(4));
    }

    private void renderGaleWaves(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        Player player = context.getPlayer();
        double px = (player != null) ? player.getHitBox().getCenterX() : 0;

        for (GaleWave w : activeWaves) {
            int sx = (int) (w.x - xLevelOffset);
            int sy = (int) (w.y - yLevelOffset);

            if (w.type == WaveType.MID_GOLDEN_CORE) {
                boolean inSlashRange = (player != null) && Math.abs(w.x - px) <= 2.6 * TILES_SIZE;
                int r = scale(inSlashRange ? 18 : 15);
                RadialGradientPaint glow = new RadialGradientPaint(
                        new Point2D.Float(sx, sy), r,
                        new float[]{0.0f, 0.55f, 1.0f},
                        new Color[]{Color.WHITE, GOLD_BRIGHT, new Color(255, 160, 0, 0)}
                );
                g2d.setPaint(glow);
                g2d.fillOval(sx - r, sy - r, r * 2, r * 2);

                if (inSlashRange) {
                    int ringR = scale(21);
                    g2d.setColor(Color.WHITE);
                    g2d.setStroke(new BasicStroke(2.0f * SCALE));
                    g2d.drawOval(sx - ringR, sy - ringR, ringR * 2, ringR * 2);
                }

                AffineTransform old = g2d.getTransform();
                g2d.translate(sx, sy);
                g2d.rotate(w.spinAngle);
                Path2D.Double star = buildFourPointStar(scale(inSlashRange ? 20 : 16), scale(4));
                g2d.setColor(inSlashRange ? Color.WHITE : GOLD_BRIGHT);
                g2d.fill(star);
                g2d.setTransform(old);

                g2d.setFont(UIButtonRenderer.getFont((inSlashRange ? 11.0f : 9.5f) * SCALE));
                g2d.setColor(inSlashRange ? Color.WHITE : GOLD_BRIGHT);
                g2d.drawString("[X] BOOST!", sx - scale(24), sy - scale(18));
            }
            else {
                AffineTransform old = g2d.getTransform();
                g2d.translate(sx, sy);
                double dirSign = Math.signum(w.vx);
                int bw = scale(18);
                int bh = scale(24);

                Path2D.Double crescent = new Path2D.Double();
                crescent.moveTo(-dirSign * bw * 0.4, -bh * 0.5);
                crescent.quadTo(dirSign * bw * 0.8, 0, -dirSign * bw * 0.4, bh * 0.5);
                crescent.quadTo(dirSign * bw * 0.15, 0, -dirSign * bw * 0.4, -bh * 0.5);
                crescent.closePath();

                g2d.setColor(EMERALD_BRIGHT);
                g2d.fill(crescent);
                g2d.setColor(Color.WHITE);
                g2d.scale(0.65, 0.65);
                g2d.fill(crescent);
                g2d.setTransform(old);

                g2d.setFont(UIButtonRenderer.getFont(8.5f * SCALE));
                g2d.setColor(EMERALD_BRIGHT);
                g2d.drawString("JUMP!", sx - scale(14), sy - scale(16));
            }
        }
    }

    private void renderTetherBannerAndPrompts(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        KeyboardController kc = Framework.getInstance().getKeyboardController();
        String attackKey = kc.getKeyName("Attack").toUpperCase();
        String dashKey = kc.getKeyName("Dash").toUpperCase();

        g2d.setFont(UIButtonRenderer.getFont(10.0f * SCALE));
        if (isPlayerInBreakZone() && state == State.TETHER_TUG_OF_WAR) {
            Player player = context.getPlayer();
            String prompt = "[" + attackKey + "] OR [" + dashKey + "] SHATTER THE GALE!";
            g2d.setFont(UIButtonRenderer.getFont(13.0f * SCALE));
            FontMetrics pfm = g2d.getFontMetrics();
            int px = (int) (player.getHitBox().getCenterX() - xLevelOffset) - pfm.stringWidth(prompt) / 2;
            int py = (int) (player.getHitBox().y - yLevelOffset - 22 * SCALE);

            g2d.setColor(new Color(0, 0, 0, 230));
            g2d.drawString(prompt, px + 1, py + 1);
            g2d.setColor(GOLD_BRIGHT);
            g2d.drawString(prompt, px, py);
        }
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

    public boolean isActive() {
        return state != State.INACTIVE;
    }

    public void reset() {
        if (context != null) {
            context.getScreenEffectsManager().setLetterboxActive(false);
            context.getLightManager().releaseAmbientDarkness();
        }
        this.state = State.INACTIVE;
        this.roric = null;
        this.cooldownTicks = 0;
        this.totalActiveTicks = 0;
        this.playerLungeOffsetX = 0;
        this.playerLungeOffsetY = 0;
        this.surgeBoostVx = 0;
        this.shots.clear();
        this.deflectedStreaks.clear();
        this.activeWaves.clear();
        this.flareTick = 0;
    }
}