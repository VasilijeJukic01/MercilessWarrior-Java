package platformer.event.handlers;

import platformer.animation.Anim;
import platformer.audio.Audio;
import platformer.audio.types.Sound;
import platformer.core.GameContext;
import platformer.event.EventBus;
import platformer.event.EventHandler;
import platformer.event.events.BossDefeatedEvent;
import platformer.event.events.roric.RoricCloneEvent;
import platformer.event.events.roric.RoricEffectEvent;
import platformer.event.events.roric.RoricPhaseChangeEvent;
import platformer.event.events.roric.RoricTeleportEvent;
import platformer.model.effects.EffectManager;
import platformer.model.effects.ScreenEffectsManager;
import platformer.model.effects.particles.DustType;
import platformer.model.entities.Direction;
import platformer.model.entities.enemies.Enemy;
import platformer.model.entities.enemies.boss.Roric;
import platformer.model.entities.enemies.boss.roric.RoricClone;
import platformer.model.entities.enemies.boss.roric.RoricPhaseManager;
import platformer.model.entities.player.Player;
import platformer.model.gameObjects.ObjType;
import platformer.model.gameObjects.npc.Npc;
import platformer.model.gameObjects.npc.NpcType;
import platformer.physics.CollisionDetector;
import platformer.state.types.PlayingState;

import java.awt.*;
import java.util.Random;

import static platformer.constants.Constants.SCALE;
import static platformer.constants.Constants.scale;

/**
 * Handles all event logic for the {@link Roric} boss fight, including phase transitions and time-based attacks.
 * <p>
 * This class is the central choreographer for the Roric encounter's pacing and special effects.
 * <p>
 * Crucially, it also implements {@link EventHandler} to manage its own internal timers. The {@code continuousUpdate}
 * method checks the elapsed fight time to trigger precisely timed effects, most notably the rapid-fire screen flashes during
 * the 'Bridge' phase. This decouples the time-sensitive fight script from the boss's core AI logic.
 *
 * @see Roric
 * @see RoricPhaseManager
 * @see EventHandler
 */
public class RoricEventHandler implements EventHandler {

    private static final Color EMERALD_FLASH = new Color(95, 255, 165);
    private static final Color EMERALD_TELEPORT = new Color(110, 255, 190);
    private static final long BRIDGE_AIM_LEAD_MS = 380L;

    private final GameContext context;
    private final ScreenEffectsManager screenEffectsManager;
    private final EffectManager effectManager;
    private Roric roricInstance = null;

    // Rain Phase
    private boolean celestialAuraActive = false;

    // Bridge Phase
    private boolean isPhaseThreeActive = false;
    private final long[] phaseThreeTimings = { 94500, 95300, 96100, 97800, 99400, 101100, 101800, 102600, 103900, 105100 };
    private int phaseThreeAimIndex = 0;
    private int phaseThreeShotIndex = 0;

    // Finale Phase
    private boolean isFinaleActive = false;
    private final long[] finaleFlashTimings = { 132600, 134200, 135800, 137400, 139100, 140700, 142400, 144100, 145700, 147400, 149100, 150800, 152400, 154000, 155600, 157200, 159000 };
    private int finaleFlashIndex = 0;

    // Victory Phase
    private SequenceState currSequence = SequenceState.INACTIVE;
    private int sequenceTimer = 0;
    private float ogMusicVol = 0;
    private boolean dialogueOpened = false;

    private static final int HOLD_DURATION = 80;
    private static final int FADE_DURATION = 300;

    /**
     * Handles the state machine for Roric's victory cinematic.
     * <p>
     * The cinematic follows a Hold & Fade pattern:
     * BURST_HOLD: Triggers a green wash to obscure the screen while the boss entity is swapped for the NPC entity. <br>
     * FADE_OUT: Gradually reduces the music volume and the green wash alpha to reveal the environment and the grounded NPC. <br>
     * AWAIT_DIALOGUE: Triggers the dialogue system and waits for the player to finish reading before notifying the global game flow. <br>
     */
    private enum SequenceState {
        INACTIVE, BURST_HOLD, FADE_OUT, AWAIT_DIALOGUE
    }

    public RoricEventHandler(GameContext context) {
        this.context = context;
        this.effectManager = context.getEffectManager();
        this.screenEffectsManager = context.getScreenEffectsManager();
    }

    public void onPhaseChange(RoricPhaseChangeEvent event) {
        Roric roric = context.getEnemyManager().getRoricInstance();
        if (roric != null && event.newPhase() != RoricPhaseManager.RoricPhase.ASSAULT) {
            roric.getAttackHandler().interruptAndIdle();
        }
        handlePhaseChange(event.newPhase());
    }

    public void onRoricTeleport(RoricTeleportEvent event) {
        double wx = event.location().getX(), wy = event.location().getY();
        if (isPhaseThreeActive) {
            if (event.isTeleportIn()) {
                int sx = (int) wx - context.getCamera().getXOffset();
                int sy = (int) wy - context.getCamera().getYOffset();
                screenEffectsManager.triggerShockwave(sx, sy, scale(65), 14, EMERALD_TELEPORT);
            }
            return;
        }
        if (event.isTeleportIn()) {
            effectManager.spawnDustParticles(wx, wy, 28, DustType.RORIC_TELEPORT_IN, 0, null);
            int sx = (int) wx - context.getCamera().getXOffset();
            int sy = (int) wy - context.getCamera().getYOffset();
            screenEffectsManager.triggerShockwave(sx, sy, scale(75), 18, EMERALD_TELEPORT);
            screenEffectsManager.triggerShake(8, 3.8);
        }
        else effectManager.spawnDustParticles(wx, wy, 32, DustType.RORIC_TELEPORT_OUT, 0, null);
    }

    public void onRoricClone(RoricCloneEvent event) {
        double wx = event.location().getX(), wy = event.location().getY();
        int sx = (int) wx - context.getCamera().getXOffset();
        int sy = (int) wy - context.getCamera().getYOffset();
        screenEffectsManager.triggerShockwave(sx, sy, scale(72), 16, EMERALD_FLASH);
        if (!isPhaseThreeActive) {
            effectManager.spawnDustParticles(wx, wy, 32, DustType.RORIC_SUMMON, 0, null);
        }
    }

    public void onRoricEffect(RoricEffectEvent event) {
        Roric roric = event.roric();
        switch (event.effectType()) {
            case JUMP -> handleJumpEvent(roric);
            case LAND -> handleLandEvent(roric);
            case REPOSITIONING -> handleRepositioningEvent(roric);
            case BEAM_CHARGE_START -> handleBeamChargeStart(roric);
            case BEAM_CHARGE_END -> handleBeamChargeEnd(roric);
            case CELESTIAL_RAIN_START -> handleCelestialRainStart(roric);
            case CELESTIAL_RAIN_END -> handleCelestialRainEnd(roric);
        }
    }

    @Override
    public void pause() {
        Roric roric = context.getEnemyManager().getRoricInstance();
        if (roric != null) roric.getPhaseManager().pause();
    }

    @Override
    public void unpause() {
        Roric roric = context.getEnemyManager().getRoricInstance();
        if (roric != null) roric.getPhaseManager().unpause();
    }

    /**
     * Called every frame by the GameState. This method checks the elapsed fight time to trigger precisely scripted events.
     * It is primarily used to fire off the rapid succession of screen flashes during Roric's 'Bridge' (Phase 3) sequence.
     */
    @Override
    public void continuousUpdate() {
        if (currSequence != SequenceState.INACTIVE) {
            processVictorySequence();
            return;
        }

        Roric roric = context.getEnemyManager().getRoricInstance();
        long elapsedTime = (roric != null) ? roric.getPhaseManager().getFightElapsedMs() : 0;

        if (isPhaseThreeActive && roric != null) {
            updateBridgeBeatChoreography(roric, elapsedTime);
        }

        if (celestialAuraActive && roricInstance != null && roricInstance.isAlive()) {
            effectManager.spawnDustParticles(roricInstance.getHitBox().getCenterX(), roricInstance.getHitBox().getCenterY(), 2, DustType.CELESTIAL_AURA, 0, roricInstance);
        }
        if (isFinaleActive && finaleFlashIndex < finaleFlashTimings.length && elapsedTime >= finaleFlashTimings[finaleFlashIndex]) {
            context.getLightManager().setCurrentAmbientAlpha(0);
            screenEffectsManager.triggerLightningStrobe(EMERALD_FLASH, 115, false);
            screenEffectsManager.triggerShake(18, 9.5);
            finaleFlashIndex++;
        }
    }

    private void updateBridgeBeatChoreography(Roric roric, long elapsedTime) {
        int[][] lvlData = roric.getLevelDataForAI();
        Player player = context.getPlayer();

        if (phaseThreeAimIndex < phaseThreeTimings.length && elapsedTime >= phaseThreeTimings[phaseThreeAimIndex] - BRIDGE_AIM_LEAD_MS) {
            roric.getAttackHandler().prepareBridgeBeat(phaseThreeAimIndex, lvlData, player, context.getEnemyManager());
            phaseThreeAimIndex++;
        }

        if (phaseThreeShotIndex < phaseThreeAimIndex && phaseThreeShotIndex < phaseThreeTimings.length) {
            long targetTime = phaseThreeTimings[phaseThreeShotIndex];
            float progress = 1.0f - Math.max(0.0f, Math.min(1.0f, (targetTime - elapsedTime) / (float) BRIDGE_AIM_LEAD_MS));
            roric.getAttackHandler().updateBridgeAimProgress(progress, player);
        }

        if (phaseThreeShotIndex < phaseThreeTimings.length && elapsedTime >= phaseThreeTimings[phaseThreeShotIndex]) {
            context.getLightManager().setCurrentAmbientAlpha(0);
            screenEffectsManager.triggerShake(10, 5.5);
            roric.getAttackHandler().fireBridgeBeat(phaseThreeShotIndex, lvlData, player, context.getEnemyManager());
            phaseThreeShotIndex++;
        }
    }

    /**
     * Reacts to the "PHASE_CHANGE" event, updating the handler's internal state and modifying
     * the game's visual state (e.g., entering or exiting the dark phase) via GameState.
     *
     * @param newPhase The new phase of the Roric fight.
     */
    private void handlePhaseChange(RoricPhaseManager.RoricPhase newPhase) {
        context.getSpellManager().stopArrowRainTelegraph();

        if (newPhase == RoricPhaseManager.RoricPhase.INTRO) {
            context.getRainManager().startRaining();
            context.getRainManager().setStormIntensity(1.1);
            context.getLightManager().overrideAmbientDarkness(120);
        }
        else if (newPhase == RoricPhaseManager.RoricPhase.ASSAULT) {
            context.getRainManager().setStormIntensity(1.75);
            context.getLightManager().overrideAmbientDarkness(135);
            screenEffectsManager.triggerLightningStrobe(EMERALD_FLASH, 110, false);
            screenEffectsManager.triggerShake(14, 7.0);
        }

        if (newPhase == RoricPhaseManager.RoricPhase.VICTORY) {
            Roric roric = context.getEnemyManager().getRoricInstance();
            if (roric != null) {
                roric.getAttackHandler().interruptAndIdle();
                roric.setEnemyActionNoReset(Anim.IDLE);
            }
            startDefeatSequence();
            return;
        }

        if (celestialAuraActive && newPhase != RoricPhaseManager.RoricPhase.STORM) {
            handleCelestialRainEnd(context.getEnemyManager().getRoricInstance());
        }

        isPhaseThreeActive = (newPhase == RoricPhaseManager.RoricPhase.BRIDGE);
        isFinaleActive = (newPhase == RoricPhaseManager.RoricPhase.FINALE);

        if (isPhaseThreeActive) {
            context.getGameState().setDarkPhase(true);
            context.getLightManager().overrideAmbientDarkness(245);
            context.getRainManager().setStormIntensity(2.35);
            context.getProjectileManager().reset();
            context.getSpellManager().reset();
            phaseThreeAimIndex = 0;
            phaseThreeShotIndex = 0;
        }
        else if (newPhase == RoricPhaseManager.RoricPhase.STORM) {
            context.getGameState().setDarkPhase(false);
            context.getLightManager().overrideAmbientDarkness(160);
            context.getRainManager().setStormIntensity(2.65);
            screenEffectsManager.triggerLightningStrobe(EMERALD_FLASH, 160, true);
            screenEffectsManager.triggerShake(20, 10.5);
            Roric roric = context.getEnemyManager().getRoricInstance();
            if (roric != null && roric.getLevelDataForAI() != null) {
                roric.getAttackHandler().startCelestialRain(roric.getLevelDataForAI());
            }
        }
        else if (isFinaleActive) {
            context.getGameState().setDarkPhase(false);
            context.getLightManager().overrideAmbientDarkness(150);
            context.getRainManager().setStormIntensity(3.0);
            context.getRainManager().setEmeraldFinaleMode(true);
            screenEffectsManager.triggerLightningStrobe(EMERALD_FLASH, 165, true);
            screenEffectsManager.triggerShake(22, 11.0);
            finaleFlashIndex = 0;
        }
        else context.getGameState().setDarkPhase(false);
    }

    private void handleJumpEvent(Roric roric) {
        effectManager.spawnDustParticles(roric.getHitBox().getCenterX(), roric.getHitBox().getMaxY(), 10, DustType.IMPACT, 0, roric);
    }

    private void handleLandEvent(Roric roric) {
        effectManager.spawnDustParticles(roric.getHitBox().getCenterX(), roric.getHitBox().getMaxY(), 15, DustType.IMPACT, 0, roric);
    }

    private void handleRepositioningEvent(Roric roric) {
        Random rand = new Random();
        double spreadFactor = 0.6;
        double xOffset = (rand.nextDouble() - 0.5) * (roric.getHitBox().getWidth() * spreadFactor);
        double yOffset = (rand.nextDouble() - 0.5) * (roric.getHitBox().getHeight() * spreadFactor);
        effectManager.spawnDustParticles(roric.getHitBox().getCenterX() + xOffset, roric.getHitBox().getCenterY() + yOffset, 2, DustType.ETHEREAL_DASH, 0, roric);
    }

    private void handleBeamChargeStart(Roric roric) {
        effectManager.spawnDustParticles(roric.getHitBox().getCenterX(), roric.getHitBox().getCenterY(), 60, DustType.RORIC_BEAM_CHARGE, 0, roric);
    }

    private void handleBeamChargeEnd(Roric roric) {
        effectManager.clearParticlesByType(roric, DustType.RORIC_BEAM_CHARGE);
    }

    private void handleCelestialRainStart(Roric roric) {
        this.celestialAuraActive = true;
        this.roricInstance = roric;
    }

    private void handleCelestialRainEnd(Roric roric) {
        this.celestialAuraActive = false;
        effectManager.clearParticlesByType(roric, DustType.CELESTIAL_AURA);
        this.roricInstance = null;
    }

    // Ending Sequence
    private void startDefeatSequence() {
        context.getGameState().setDarkPhase(false);
        context.getLightManager().releaseAmbientDarkness();
        context.getLightManager().setCurrentAmbientAlpha(0);

        screenEffectsManager.triggerLightningStrobe(EMERALD_FLASH, 240, true);
        screenEffectsManager.triggerShake(HOLD_DURATION + 40, 15.0);
        Audio.getInstance().getAudioPlayer().playSound(Sound.LIGHTNING_1);

        Roric roricBoss = context.getEnemyManager().getRoricInstance();
        if (roricBoss != null) {
            int sx = (int) roricBoss.getHitBox().getCenterX() - context.getCamera().getXOffset();
            int sy = (int) roricBoss.getHitBox().getCenterY() - context.getCamera().getYOffset();
            screenEffectsManager.triggerShockwave(sx, sy, scale(380), 55, EMERALD_FLASH);
            roricBoss.setAlive(false);
        }

        context.getRainManager().stopRaining();
        context.getProjectileManager().reset();
        context.getSpellManager().reset();
        for (Enemy e : context.getEnemyManager().getAllEnemies()) {
            if (e instanceof RoricClone) ((RoricClone) e).kill();
        }
        context.getGameState().getBossInterface().reset();

        ogMusicVol = Audio.getInstance().getAudioPlayer().getMusicVolume();
        currSequence = SequenceState.BURST_HOLD;
        sequenceTimer = 0;
    }

    private void processVictorySequence() {
        sequenceTimer++;
        if (currSequence == SequenceState.BURST_HOLD) {
            float alpha = Math.min(1.0f, (float) sequenceTimer / (HOLD_DURATION * 0.6f));
            screenEffectsManager.setCutsceneFadeAlpha(alpha);
            if (sequenceTimer >= HOLD_DURATION) {
                currSequence = SequenceState.FADE_OUT;
                sequenceTimer = 0;
            }
        }
        else if (currSequence == SequenceState.FADE_OUT) {
            float progress = (float) sequenceTimer / FADE_DURATION;
            float fadeVol = ogMusicVol * (1.0f - progress);
            Audio.getInstance().getAudioPlayer().setMusicVolume(Math.max(0, fadeVol));
            screenEffectsManager.setCutsceneFadeAlpha(Math.max(0.0f, 1.0f - progress));

            if (sequenceTimer >= FADE_DURATION) {
                screenEffectsManager.setCutsceneFadeAlpha(0.0f);
                Audio.getInstance().getAudioPlayer().setMusicVolume(ogMusicVol);
                Audio.getInstance().getAudioPlayer().stopSong();
                spawnRoricNpcForDialogue();
                currSequence = SequenceState.AWAIT_DIALOGUE;
                dialogueOpened = false;
            }
        }
        else if (currSequence == SequenceState.AWAIT_DIALOGUE) {
            processDialogueWait();
        }
    }

    /**
     * Orchestrates the transition from the Boss Entity to a Npc.
     * <p>
     * Uses {@link CollisionDetector#getGroundY} to ensure the NPC is placed on solid ground.
     * Synchronizes the appearance of the NPC with the end of the visual fade-out to create a reveal effect.
     */
    private void spawnRoricNpcForDialogue() {
        context.getLightManager().overrideAmbientDarkness(90);
        Player player = context.getPlayer();
        int offsetX = (int) (120 * SCALE);
        int spawnX = (player.getFlipSign() == 1) ? (int) player.getHitBox().x + offsetX : (int) player.getHitBox().x - offsetX;

        Npc roricNpc = new Npc(ObjType.NPC, spawnX, 0, NpcType.RORIC);
        double floorY = CollisionDetector.getGroundY(roricNpc.getHitBox().getCenterX(), player.getHitBox().y, context.getLevelManager().getCurrentLevel().getLvlData());
        roricNpc.getHitBox().y = floorY - roricNpc.getHitBox().height;

        if (player.getHitBox().x < roricNpc.getHitBox().x) roricNpc.setDirection(Direction.RIGHT);
        else roricNpc.setDirection(Direction.LEFT);

        EventBus.getInstance().publish(new RoricTeleportEvent(new Point((int) roricNpc.getHitBox().getCenterX(), (int) roricNpc.getHitBox().getCenterY()), true));
        roricNpc.increaseDialogueIndicator();
        context.getObjectManager().addGameObject(roricNpc);
        context.getDialogueManager().activateDialogue("NpcRoric", roricNpc);
    }

    private void processDialogueWait() {
        PlayingState currentState = context.getGameState().getActiveState();
        if (currentState == PlayingState.DIALOGUE) {
            dialogueOpened = true;
        }
        else if (dialogueOpened) {
            currSequence = SequenceState.INACTIVE;
            Npc roricNpc = context.getObjectManager().getNpcByType(NpcType.RORIC);
            if (roricNpc != null) {
                EventBus.getInstance().publish(new RoricTeleportEvent(new Point((int) roricNpc.getHitBox().getCenterX(), (int) roricNpc.getHitBox().getCenterY()), false));
                roricNpc.setAlive(false);
            }
            EventBus.getInstance().publish(new BossDefeatedEvent(context.getEnemyManager().getRoricInstance()));
        }
    }

    @Override
    public void reset() {
        isPhaseThreeActive = false;
        isFinaleActive = false;
        phaseThreeAimIndex = 0;
        phaseThreeShotIndex = 0;
        finaleFlashIndex = 0;
        celestialAuraActive = false;
        roricInstance = null;
        currSequence = SequenceState.INACTIVE;
        sequenceTimer = 0;
        dialogueOpened = false;
        context.getLightManager().releaseAmbientDarkness();
        context.getRainManager().setEmeraldFinaleMode(false);
    }
}