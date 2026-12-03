package platformer.gameplay.entities.enemies.boss.roric;

import platformer.platform.debug.DebugSettings;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.boss.roric.RoricPhaseChangeEvent;
import platformer.gameplay.entities.enemies.boss.Roric;

import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Manages the multi-phase musical choreography and pacing of the Roric boss fight.
 */
public class RoricPhaseManager {

    private final Roric roric;

    public enum RoricPhase {
        INTRO, ASSAULT, BRIDGE, STORM, FINALE, VICTORY
    }

    public static final long PHASE_2_START_TIME = 53 * 1000L;
    public static final long PHASE_3_START_TIME = (long) (92.75 * 1000);
    public static final long PHASE_4_START_TIME = 106 * 1000L;
    public static final long PHASE_5_START_TIME = 132 * 1000L;
    public static final long PHASE_6_START_TIME = 162 * 1000L;

    private static final long FINALE_SKYBEAM_INTERVAL_MS = 2800L;
    private static final long FINALE_INITIAL_GRACE_MS = 2200L;

    private RoricShuffleBag phaseOneBag;
    private RoricShuffleBag phaseTwoBag;
    private RoricShuffleBag phaseThreeBag;
    private RoricShuffleBag phaseFourBag;
    private RoricShuffleBag phaseFiveBag;

    private boolean fightActive = false;
    private long fightStartWallMs = 0;
    private long pausedAtWallMs = 0;
    private long totalPausedMs = 0;
    private boolean isPaused = false;
    private long phaseStartMs = 0;
    private long lastSkybeamSpawnMs = 0;
    private RoricPhase currentPhase = RoricPhase.INTRO;

    private final Random random = new Random();

    public RoricPhaseManager(Roric roric) {
        this.roric = roric;
        initShuffleBag();
    }

    private void initShuffleBag() {
        List<RoricState> baseAttacks = List.of(
                RoricState.BEAM_ATTACK,
                RoricState.ARROW_RAIN,
                RoricState.ARROW_STRIKE,
                RoricState.ARROW_ATTACK
        );
        this.phaseOneBag = new RoricShuffleBag(buildAttacks(baseAttacks, RoricState.JUMPING, RoricState.ARROW_STRIKE, RoricState.PHANTOM_BARRAGE));
        this.phaseTwoBag = new RoricShuffleBag(buildAttacks(baseAttacks, RoricState.JUMPING, RoricState.ARROW_STRIKE, RoricState.PHANTOM_BARRAGE, RoricState.SKYFALL_BARRAGE));
        this.phaseThreeBag = new RoricShuffleBag(List.of(RoricState.ARROW_ATTACK));
        this.phaseFourBag = new RoricShuffleBag(List.of(RoricState.CELESTIAL_RAIN));
        this.phaseFiveBag = new RoricShuffleBag(buildAttacks(baseAttacks, RoricState.ARROW_STRIKE, RoricState.PHANTOM_BARRAGE, RoricState.JUMPING));
    }

    /**
     * Starts the fight timer. Should be called when the Roric fight begins.
     */
    public void startFight() {
        if (!fightActive) {
            fightActive = true;
            long startOffsetMs = DebugSettings.getInstance().isRoricDebugMode() ? DebugSettings.getInstance().getRoricFightStartOffsetMs() : 0L;
            this.fightStartWallMs = System.currentTimeMillis() - startOffsetMs;
            this.totalPausedMs = 0L;
            this.pausedAtWallMs = 0L;
            this.isPaused = false;
            this.phaseStartMs = startOffsetMs;
            this.lastSkybeamSpawnMs = 0L;
        }
    }

    public void pause() {
        if (fightActive && !isPaused) {
            isPaused = true;
            pausedAtWallMs = System.currentTimeMillis();
        }
    }

    public void unpause() {
        if (fightActive && isPaused) {
            totalPausedMs += (System.currentTimeMillis() - pausedAtWallMs);
            isPaused = false;
        }
    }

    public void update() {
        if (!fightActive) return;
        long elapsedTime = getFightElapsedMs();
        RoricPhase oldPhase = currentPhase;

        if (elapsedTime >= PHASE_6_START_TIME) currentPhase = RoricPhase.VICTORY;
        else if (elapsedTime >= PHASE_5_START_TIME) currentPhase = RoricPhase.FINALE;
        else if (elapsedTime >= PHASE_4_START_TIME) currentPhase = RoricPhase.STORM;
        else if (elapsedTime >= PHASE_3_START_TIME) currentPhase = RoricPhase.BRIDGE;
        else if (elapsedTime >= PHASE_2_START_TIME) currentPhase = RoricPhase.ASSAULT;
        else currentPhase = RoricPhase.INTRO;

        if (oldPhase != currentPhase) {
            phaseStartMs = elapsedTime;
            if (currentPhase == RoricPhase.FINALE) {
                lastSkybeamSpawnMs = elapsedTime - (FINALE_SKYBEAM_INTERVAL_MS - FINALE_INITIAL_GRACE_MS);
            }
            EventBus.getInstance().publish(new RoricPhaseChangeEvent(currentPhase));
        }

        if (currentPhase == RoricPhase.FINALE) {
            RoricState st = roric.getState();
            boolean suppressSkybeam = roric.isInCombatSequence() || st == RoricState.ARROW_RAIN || st == RoricState.PHANTOM_BARRAGE;
            if (!suppressSkybeam && elapsedTime - lastSkybeamSpawnMs >= FINALE_SKYBEAM_INTERVAL_MS) {
                if (roric.getSpellManager() != null) {
                    roric.getSpellManager().spawnSkyBeam();
                }
                lastSkybeamSpawnMs = elapsedTime;
            }
        }
        else lastSkybeamSpawnMs = 0;
    }

    /**
     * Draws a random, fair attack for Roric to perform based on the current phase's Shuffle Bag.
     *
     * @return A {@link RoricState} representing the chosen attack.
     */
    public RoricState chooseNextAttack() {
        return switch (currentPhase) {
            case INTRO -> phaseOneBag.draw();
            case ASSAULT -> phaseTwoBag.draw();
            case BRIDGE -> phaseThreeBag.draw();
            case STORM -> phaseFourBag.draw();
            case FINALE -> phaseFiveBag.draw();
            case VICTORY -> RoricState.IDLE;
        };
    }

    /**
     * Checks if the aerial attack should drop a trap in the current phase.
     *
     * @return true if a trap should be spawned, false otherwise.
     */
    public boolean shouldAerialAttackDropTrap() {
        if (currentPhase == RoricPhase.ASSAULT || currentPhase == RoricPhase.FINALE) {
            return random.nextBoolean();
        }
        return false;
    }

    private static List<RoricState> buildAttacks(List<RoricState> base, RoricState... additions) {
        return Stream.concat(base.stream(), Stream.of(additions)).collect(Collectors.toList());
    }

    public double getCooldownModifier() {
        if (currentPhase == RoricPhase.FINALE) return 0.72;
        if (currentPhase == RoricPhase.ASSAULT) return 0.58;
        return 0.68;
    }

    public double getAnimationSpeedModifier() {
        if (currentPhase == RoricPhase.FINALE) return 0.84;
        if (currentPhase == RoricPhase.ASSAULT) return 0.78;
        if (currentPhase == RoricPhase.BRIDGE) return 0.78;
        return 0.84;
    }

    public double getArrowSpeedMultiplier() {
        if (currentPhase == RoricPhase.BRIDGE) return 1.80;
        if (currentPhase == RoricPhase.FINALE) return 1.15;
        return 1.05;
    }

    public long getFightElapsedMs() {
        if (!fightActive) return 0L;
        long now = isPaused ? pausedAtWallMs : System.currentTimeMillis();
        return Math.max(0L, (now - fightStartWallMs) - totalPausedMs);
    }

    public void reset() {
        fightActive = false;
        fightStartWallMs = 0L;
        pausedAtWallMs = 0L;
        totalPausedMs = 0L;
        isPaused = false;
        phaseStartMs = 0L;
        lastSkybeamSpawnMs = 0L;
        currentPhase = RoricPhase.INTRO;
    }

    public long getPhaseElapsedMs() {
        return Math.max(0L, getFightElapsedMs() - phaseStartMs);
    }

    public boolean isFightActive() {
        return fightActive;
    }

    public RoricPhase getCurrentPhase() {
        return currentPhase;
    }
}