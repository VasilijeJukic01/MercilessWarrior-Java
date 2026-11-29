package platformer.model.entities.enemies.boss.roric;

import platformer.animation.Anim;
import platformer.event.EventBus;
import platformer.event.events.roric.RoricBarrageRequestedEvent;
import platformer.event.events.roric.RoricCloneEvent;
import platformer.event.events.roric.RoricEffectEvent;
import platformer.event.events.roric.RoricTeleportEvent;
import platformer.model.entities.Direction;
import platformer.model.entities.enemies.EnemyManager;
import platformer.model.entities.enemies.boss.Roric;
import platformer.model.entities.player.Player;
import platformer.model.projectiles.ProjectileFactory;
import platformer.model.projectiles.types.RoricArrow;
import platformer.model.spells.SpellManager;

import java.awt.*;
import java.util.Random;

import static platformer.constants.Constants.*;
import static platformer.physics.CollisionDetector.canMoveHere;
import static platformer.physics.CollisionDetector.getGroundY;

/**
 * Handles the AI, attack patterns, and state transitions for the {@link Roric} boss.
 * This class acts as the "cognitive layer" for the boss, implementing a state machine that dictates Roric's behavior.
 * It makes decisions based on the current state, and player position, abstracting this complex logic from the core {@code Roric} entity class.
 *
 * @see Roric
 * @see RoricState
 */
public class RoricAttackHandler {

    private final Roric roric;
    private final RoricPhaseManager phaseManager;

    // Aerial State & Repositioning
    private RoricState queuedActionAfterJump = null;
    private boolean isFloating = false;
    private boolean isRepositioning = false;
    private boolean aerialAttackPerformedThisJump = false;
    private double repositionTargetX = 0;
    private static final double REPOSITION_SPEED = 3.5 * SCALE;
    private static final double REPOSITION_DISTANCE = 6.0 * TILES_SIZE;
    private static final double MIN_DISTANCE_AFTER_TELEPORT = 3 * TILES_SIZE;
    private static final int ARENA_EDGE_BUFFER_TILES = 3;
    private static final int ARENA_CENTER_BUFFER_TILES = 2;

    // Skyfall Barrage State
    private int skyfallBeamCount = 0;
    private int skyfallBeamTimer = 0;
    private static final int SKYFALL_BEAM_COOLDOWN = 130;
    private static final double PREDICTION_FACTOR = 75.0;

    // Phase 4
    private int celestialRainTimer = 0;
    private int volleyTimer = 0;
    private int volleyNumber = 0;
    private int lastStormStage = 1;
    private static final int CELESTIAL_RAIN_DURATION = 5600;

    // Attack Variation State
    private static final double BLADE_STRIKE_TELEPORT_COOLDOWN = 3.8;
    private boolean beamChargeEventPublished = false;
    private boolean beamFiredThisAttack = false;
    private boolean bladeStrikeSoundPlayed = false;
    private boolean introTetherTrigger = false;
    private boolean assaultBarrageTrigger = false;

    // Phase 3
    private boolean bridgeHovering = false;
    private double lockedBridgeAimAngle = 0.0;
    private int bridgeVanishTimer = 0;
    private int currentBridgeBeat = 0;
    private int twinOrbVanishTimer = 0;

    private final Random random = new Random();

    public RoricAttackHandler(Roric roric, RoricPhaseManager phaseManager) {
        this.roric = roric;
        this.phaseManager = phaseManager;
    }

    /**
     * The main update loop for the AI. It acts as the central hub of the state machine, executing behavior corresponding to Roric's current {@link RoricState}.
     *
     * @param levelData        The level's collision map.
     * @param player           The player entity.
     * @param spellManager     Manager for creating spell effects.
     * @param enemyManager     Manager for creating enemy entities (clones).
     */
    public void update(int[][] levelData, Player player, SpellManager spellManager, EnemyManager enemyManager) {
        clampInsideArena(levelData);

        if (twinOrbVanishTimer > 0) {
            twinOrbVanishTimer--;
            roric.setAirSpeed(0);
            roric.setXSpeed(0);
            if (twinOrbVanishTimer == 0) {
                reappear();
            }
            return;
        }

        if (phaseManager.getCurrentPhase() == RoricPhaseManager.RoricPhase.BRIDGE) {
            if (bridgeVanishTimer > 0) {
                bridgeVanishTimer--;
                if (bridgeVanishTimer == 0 && bridgeHovering) {
                    if (currentBridgeBeat >= 9) {
                        roric.setCinematicPose(Anim.IDLE, 0, Direction.LEFT, true);
                    }
                    else roric.setVisible(false);
                }
            }
            if (bridgeHovering) {
                roric.setAirSpeed(0);
                roric.setXSpeed(0);
            }
            return;
        }

        // Tempest Gale Tether
        if (!introTetherTrigger && phaseManager.getCurrentPhase() == RoricPhaseManager.RoricPhase.INTRO && phaseManager.getFightElapsedMs() >= 24000L && roric.getState() == RoricState.IDLE && !roric.isInAir()) {
            introTetherTrigger = true;
            EventBus.getInstance().publish(new RoricBarrageRequestedEvent(roric, true));
            return;
        }
        if (!assaultBarrageTrigger && phaseManager.getCurrentPhase() == RoricPhaseManager.RoricPhase.ASSAULT && phaseManager.getFightElapsedMs() >= 68000L && roric.getState() == RoricState.IDLE && !roric.isInAir()) {
            assaultBarrageTrigger = true;
            EventBus.getInstance().publish(new RoricBarrageRequestedEvent(roric, true));
            return;
        }

        switch (roric.getState()) {
            case IDLE -> handleIdleState(levelData);
            case JUMPING -> handleJumpingState();
            case ARROW_STRIKE -> handleBladeStrikeAttack(player);
            case AERIAL_ATTACK -> {
                if (!roric.isInAir()) {
                    finishAnimation();
                    return;
                }
                handleAerialAttack(levelData, player, spellManager);
            }
            case REPOSITIONING -> handleRepositioning(player);
            case ARROW_ATTACK -> handleArrowAttack();
            case BEAM_ATTACK -> handleBeamAttack(spellManager);
            case ARROW_RAIN -> {}
            case PHANTOM_BARRAGE -> handlePhantomBarrage(enemyManager, levelData);
            case SKYFALL_BARRAGE -> handleSkyfallBarrage(player, spellManager, levelData);
            case CELESTIAL_RAIN -> handleCelestialRain();
            case COOLDOWN -> handleCooldownState();
        }
    }

    private void clampInsideArena(int[][] levelData) {
        if (levelData == null) return;
        double minX = 2.4 * TILES_SIZE;
        double maxX = (levelData.length - 3.6) * TILES_SIZE;
        if (roric.getHitBox().x < minX) {
            roric.getHitBox().x = minX;
            roric.setXSpeed(0);
        }
        else if (roric.getHitBox().x > maxX) {
            roric.getHitBox().x = maxX;
            roric.setXSpeed(0);
        }
    }

    private void handleIdleState(int[][] levelData) {
        if (!roric.isStart() || roric.getCooldown()[0] > 0) return;

        Player player = roric.getCurrentPlayerTarget();
        if (player == null) return;

        RoricState nextAttack = phaseManager.chooseNextAttack();
        switch (nextAttack) {
            case JUMPING -> {
                roric.setState(RoricState.JUMPING);
                roric.jump(levelData);
            }
            case BEAM_ATTACK -> {
                repositionForRangedAttack(RoricState.BEAM_ATTACK, levelData, player);
                beamFiredThisAttack = false;
                beamChargeEventPublished = false;
            }
            case ARROW_RAIN -> repositionForRangedAttack(RoricState.ARROW_RAIN, levelData, player);
            case PHANTOM_BARRAGE -> {
                roric.setState(RoricState.PHANTOM_BARRAGE);
                roric.setEnemyAction(Anim.BLOCK);
            }
            case ARROW_STRIKE -> {
                teleportCloseToPlayer(levelData, player, 1.3);
                targetPlayer(player);
                roric.setState(RoricState.ARROW_STRIKE);
                roric.setAttackCooldown(BLADE_STRIKE_TELEPORT_COOLDOWN * phaseManager.getCooldownModifier());
                roric.setEnemyAction(Anim.IDLE);
                roric.setAttackCheck(false);
                bladeStrikeSoundPlayed = false;
            }
            case ARROW_ATTACK -> repositionForRangedAttack(RoricState.ARROW_ATTACK, levelData, player);
            case SKYFALL_BARRAGE -> {
                roric.setState(RoricState.SKYFALL_BARRAGE);
                startSkyfallBarrage();
            }
            case CELESTIAL_RAIN -> startCelestialRain(levelData);
            default -> {}
        }
    }

    /**
     * Handles Roric's jumping state. If he has sufficient air speed, he transitions to the AERIAL_ATTACK state.
     * This is where he can perform aerial maneuvers and attacks.
     */
    private void handleJumpingState() {
        if (queuedActionAfterJump == null) {
            if (roric.getAirSpeed() >= 0 && !isFloating && !aerialAttackPerformedThisJump) {
                isFloating = true;
                roric.setAirSpeed(0);
                roric.setXSpeed(0);
                roric.setState(RoricState.AERIAL_ATTACK);
                aerialAttackPerformedThisJump = true;
            }
        }
    }

    /**
     * Handles the logic for the Blade Strike attack. The attack hitbox becomes active only during
     * specific animation frames (5 through 8) to synchronize with the visual sword swing.
     * The `attackCheck` flag ensures damage is applied only once per swing.
     *
     * @param player The player entity to check for hits.
     */
    private void handleBladeStrikeAttack(Player player) {
        if (roric.getCooldown()[0] > 0) return;
        if (roric.getEnemyAction() != Anim.ATTACK_1) {
            targetPlayer(player);
            roric.setEnemyAction(Anim.ATTACK_1);
            roric.setAttackCheck(false);
            bladeStrikeSoundPlayed = false;
        }
        if (roric.getAnimIndex() >= 1 && roric.getAnimIndex() <= 6 && !roric.isAttackCheck()) {
            if (roric.tryParryIntoBarrage(player)) {
                return;
            }
        }
        if (roric.getAnimIndex() == 5 && !bladeStrikeSoundPlayed) {
            bladeStrikeSoundPlayed = true;
            roric.getAudioHandler().playBladeStrike();
        }
        if (roric.getAnimIndex() >= 5 && roric.getAnimIndex() <= 8 && !roric.isAttackCheck()) {
            roric.checkEntityHit(roric.getAttackBox(), player);
            roric.setAttackCheck(true);
        }
    }

    private void handleAerialAttack(int[][] levelData, Player player, SpellManager spellManager) {
        if (isRepositioning) return;

        if (roric.getEnemyAction() != Anim.SPELL_2) {
            if (isPlayerInBlindSpot(player)) {
                roric.setState(RoricState.REPOSITIONING);
                setupRepositioning(player, levelData);
            }
            else roric.prepareToFire(player);
        }

        if (roric.getEnemyAction() == Anim.SPELL_2) {
            if (roric.getAnimIndex() == 6 && !roric.isAttackCheck()) {
                boolean dropTrap = phaseManager.shouldAerialAttackDropTrap();
                RoricPhaseManager.RoricPhase phase = phaseManager.getCurrentPhase();

                if (spellManager != null && (phase == RoricPhaseManager.RoricPhase.ASSAULT || phase == RoricPhaseManager.RoricPhase.FINALE) && random.nextDouble() < 0.35) {
                    roric.getAudioHandler().playBeamFire();
                    EventBus.getInstance().publish(new RoricTeleportEvent(new Point((int) roric.getHitBox().getCenterX(), (int) roric.getHitBox().getCenterY()), false));
                    roric.setVisible(false);
                    isFloating = false;
                    twinOrbVanishTimer = 235;
                    spellManager.activateSweepingRoricBeam();
                }
                else if (phase == RoricPhaseManager.RoricPhase.FINALE || phase == RoricPhaseManager.RoricPhase.ASSAULT || random.nextDouble() < 0.55) {
                    roric.getAudioHandler().playFanVolley();
                    ProjectileFactory.createRoricGaleFan(roric, player, 3, dropTrap);
                }
                else {
                    roric.getAudioHandler().playArrowShot();
                    ProjectileFactory.createRoricAngledArrow(roric, player, dropTrap);
                }
                roric.setAttackCheck(true);
            }
        }
    }

    /**
     * Executes a repositioning maneuver (jump or teleport) before a ranged attack, based on the current phase.
     *
     * @param attackState The attack Roric should perform after repositioning.
     * @param levelData The level's collision data.
     * @param player The player entity.
     */
    private void repositionForRangedAttack(RoricState attackState, int[][] levelData, Player player) {
        RoricPhaseManager.RoricPhase phase = phaseManager.getCurrentPhase();
        boolean shouldTeleport = switch (phase) {
            case INTRO -> random.nextBoolean();
            case ASSAULT -> random.nextDouble() <= 0.7;
            default -> true;
        };

        if (shouldTeleport) {
            teleport(levelData, player, 8);
            targetPlayer(player);
            roric.setState(attackState);
            switch (attackState) {
                case BEAM_ATTACK -> roric.setEnemyAction(Anim.SPELL_1);
                case ARROW_RAIN -> {
                    roric.setEnemyAction(Anim.SPELL_3);
                    roric.getSpellManager().startArrowRainTelegraph(player);
                }
                case ARROW_ATTACK -> roric.setEnemyAction(Anim.ATTACK_2);
                default -> {}
            }
        }
        else {
            this.queuedActionAfterJump = attackState;
            roric.setState(RoricState.JUMPING);
            roric.jump(levelData);
        }
    }

    /**
     * Calculates the target position for an aerial repositioning dash.
     *
     * @param player The player entity.
     * @param levelData The level's collision map.
     */
    private void setupRepositioning(Player player, int[][] levelData) {
        isRepositioning = true;
        boolean playerIsToTheLeft = player.getHitBox().getCenterX() < roric.getHitBox().getCenterX();
        double minX = 3.0 * TILES_SIZE;
        double maxX = (levelData.length - 4.0) * TILES_SIZE;
        double idealDashTarget = Math.max(minX, Math.min(maxX, playerIsToTheLeft ? roric.getHitBox().x + REPOSITION_DISTANCE : roric.getHitBox().x - REPOSITION_DISTANCE));
        double fallbackDashTarget = Math.max(minX, Math.min(maxX, playerIsToTheLeft ? roric.getHitBox().x - REPOSITION_DISTANCE : roric.getHitBox().x + REPOSITION_DISTANCE));

        if (canDashTo(idealDashTarget, levelData)) repositionTargetX = idealDashTarget;
        else if (canDashTo(fallbackDashTarget, levelData)) repositionTargetX = fallbackDashTarget;
        else {
            isRepositioning = false;
            roric.setState(RoricState.AERIAL_ATTACK);
            roric.prepareToFire(player);
            return;
        }
        roric.setAnimIndex(9);
    }

    /**
     * Executes the aerial dash, performing a linear interpolation of the position towards the target.
     *
     * @param player The player entity.
     */
    private void handleRepositioning(Player player) {
        boolean finishedReposition = false;
        if (isRepositioning) {
            EventBus.getInstance().publish(new RoricEffectEvent(roric, RoricEffectEvent.RoricEffectType.REPOSITIONING));
        }
        if (roric.getHitBox().x < repositionTargetX) {
            roric.getHitBox().x += REPOSITION_SPEED;
            if (roric.getHitBox().x >= repositionTargetX) finishedReposition = true;
        }
        else {
            roric.getHitBox().x -= REPOSITION_SPEED;
            if (roric.getHitBox().x <= repositionTargetX) finishedReposition = true;
        }

        if (finishedReposition) {
            roric.getHitBox().x = repositionTargetX;
            isRepositioning = false;
            roric.setState(RoricState.AERIAL_ATTACK);
            roric.prepareToFire(player);
        }
    }

    /**
     * Fires a straight projectile during the ATTACK_2 animation.
     */
    private void handleArrowAttack() {
        if (roric.getAnimIndex() == 9 && !roric.isAttackCheck()) {
            RoricArrow.Mode mode = (random.nextDouble() < 0.45) ? RoricArrow.Mode.RICOCHET : RoricArrow.Mode.STANDARD;
            roric.getAudioHandler().playArrowShot();
            ProjectileFactory.createRoricArrow(roric, phaseManager.getArrowSpeedMultiplier(), mode);
            roric.setAttackCheck(true);
        }
    }

    /**
     * Activates a beam attack during the SPELL_1 animation.
     */
    private void handleBeamAttack(SpellManager spellManager) {
        if (roric.getAnimIndex() == 1 && !beamChargeEventPublished) {
            roric.getAudioHandler().playBeamCharge();
            EventBus.getInstance().publish(new RoricEffectEvent(roric, RoricEffectEvent.RoricEffectType.BEAM_CHARGE_START));
            beamChargeEventPublished = true;
        }
        if (roric.getAnimIndex() == 8 && !beamFiredThisAttack) {
            roric.getAudioHandler().playBeamFire();
            spellManager.activateRoricBeam(roric);
            EventBus.getInstance().publish(new RoricEffectEvent(roric, RoricEffectEvent.RoricEffectType.BEAM_CHARGE_END));
            beamFiredThisAttack = true;
        }
    }

    /**
     * Initiates the Phantom Barrage attack. Roric jumps and spawns a clone that fires at the player.
     *
     * @param enemyManager Manager used to spawn the Roric clone.
     * @param levelData    The level's collision map.
     */
    private void handlePhantomBarrage(EnemyManager enemyManager, int[][] levelData) {
        if (roric.getAnimIndex() == 0 && !roric.isAttackCheck()) {
            roric.setAttackCheck(true);
            Player player = roric.getCurrentPlayerTarget();
            if (player == null) return;

            double arenaW = levelData.length * TILES_SIZE;
            double groundY = getGroundY(arenaW / 2.0, 4.0 * TILES_SIZE, levelData);
            double leftSideX = 2.8 * TILES_SIZE;
            double rightSideX = (levelData.length - 4.4) * TILES_SIZE;
            int spawnY = (int) (groundY - TILES_SIZE * 2);

            boolean spawnTwinFlank = (phaseManager.getCurrentPhase() == RoricPhaseManager.RoricPhase.FINALE) && random.nextDouble() < 0.45;
            roric.getAudioHandler().playCloneSummon();

            if (spawnTwinFlank) {
                teleportToSide();
                targetPlayer(player);
                EventBus.getInstance().publish(new RoricCloneEvent(new Point((int) leftSideX, (int) roric.getHitBox().getCenterY())));
                EventBus.getInstance().publish(new RoricCloneEvent(new Point((int) rightSideX, (int) roric.getHitBox().getCenterY())));
                enemyManager.spawnRoricClone((int) leftSideX, spawnY);
                enemyManager.spawnRoricClone((int) rightSideX, spawnY);
            }
            else {
                boolean roricGoesRight = player.getHitBox().getCenterX() < arenaW / 2.0;
                int spawnX = roricGoesRight ? (int) leftSideX : (int) rightSideX;
                teleportToSide();
                targetPlayer(player);
                EventBus.getInstance().publish(new RoricCloneEvent(new Point(spawnX, (int) roric.getHitBox().getCenterY())));
                enemyManager.spawnRoricClone(spawnX, spawnY);
            }

            roric.setState(RoricState.JUMPING);
            roric.jump(levelData);
            roric.setAttackCooldown(15 * phaseManager.getCooldownModifier());
        }
    }

    /**
     * Handles the Skyfall Barrage attack, where Roric is off-screen.
     * It periodically spawns sky beams that target the player's predicted future position using a simple kinematic model with a stochastic element.
     *
     * @param player       The player entity.
     * @param spellManager The spell manager to create the beams.
     * @param levelData    The level's collision map.
     */
    private void handleSkyfallBarrage(Player player, SpellManager spellManager, int[][] levelData) {
        skyfallBeamTimer++;
        if (skyfallBeamTimer >= SKYFALL_BEAM_COOLDOWN) {
            skyfallBeamTimer = 0;
            if (skyfallBeamCount < 4) {
                double playerSpeedX = player.getHorizontalSpeed();
                double targetX = player.getHitBox().getCenterX() + playerSpeedX * PREDICTION_FACTOR * (random.nextDouble() + 0.5);
                targetX = Math.max(TILES_SIZE * 2, Math.min(targetX, (levelData.length - 2) * TILES_SIZE));
                spellManager.spawnSkyBeamAt((int) targetX);
                skyfallBeamCount++;
            }
            else reappear();
        }
    }

    private void reappear() {
        roric.setVisible(true);
        Player player = roric.getCurrentPlayerTarget();
        int[][] levelData = roric.getLevelDataForAI();
        if (player != null && levelData != null) {
            double playerX = player.getHitBox().getCenterX();
            double arenaCenterX = (levelData.length * TILES_SIZE) / 2.0;
            if (playerX < arenaCenterX) {
                roric.getHitBox().x = (levelData.length - 5.0) * TILES_SIZE;
                roric.setDirection(Direction.LEFT);
            }
            else {
                roric.getHitBox().x = 4.0 * TILES_SIZE;
                roric.setDirection(Direction.RIGHT);
            }
            double groundY = getGroundY(roric.getHitBox().getCenterX(), 4.0 * TILES_SIZE, levelData);
            roric.getHitBox().y = groundY - roric.getHitBox().height - 1;
            roric.setInAir(false);
            roric.setAirSpeed(0);
            roric.setXSpeed(0);
        }
        else {
            roric.getHitBox().x = 12.5 * TILES_SIZE;
        }

        EventBus.getInstance().publish(new RoricTeleportEvent(new Point((int) roric.getHitBox().getCenterX(), (int) roric.getHitBox().getCenterY()), true));
        roric.setState(RoricState.IDLE);
        roric.setEnemyAction(Anim.IDLE);
        roric.setAttackCooldown(RORIC_IDLE_COOLDOWN * phaseManager.getCooldownModifier());
    }

    // Phase 4
    private void handleCelestialRain() {
        celestialRainTimer++;
        long phaseMs = phaseManager.getPhaseElapsedMs();
        int stage = (phaseMs < 8500L) ? 1 : (phaseMs < 17000L ? 2 : 3);
        if (stage != lastStormStage) {
            lastStormStage = stage;
            volleyTimer = 0;
            volleyNumber = 0;
        }

        volleyTimer++;
        if (stage == 1) updateVerticalSkyDropStage();
        else if (stage == 2) updateHorizontalSideWallStage();
        else updateClassicCelestialVortexStage();

        if (celestialRainTimer >= CELESTIAL_RAIN_DURATION) {
            stopCelestialRain();
        }
    }

    private void updateVerticalSkyDropStage() {
        if (volleyTimer != 15 && volleyTimer % 215 != 0) return;

        int[][] lvlData = roric.getLevelDataForAI();
        if (lvlData == null) return;
        roric.getAudioHandler().playOrbVolley();

        double centerX = (lvlData.length * TILES_SIZE) * 0.5;
        double floorY = getGroundY(centerX, 5.0 * TILES_SIZE, lvlData);
        int baseSkyY = (int) (2.2 * TILES_SIZE);

        int minTile = 0;
        int maxTile = lvlData.length - 1;
        int midTile = (minTile + maxTile) / 2;

        Player player = roric.getCurrentPlayerTarget();
        int playerTile = (player != null) ? (int) Math.round(player.getHitBox().getCenterX() / TILES_SIZE) : midTile;

        int safeMin = 4;
        int safeMax = maxTile - 4;
        int offsetTiles = 3 + random.nextInt(2);
        int dir;
        if (playerTile - offsetTiles < safeMin) dir = 1;
        else if (playerTile + offsetTiles > safeMax) dir = -1;
        else dir = random.nextBoolean() ? 1 : -1;

        int primaryGapCenter = Math.max(safeMin, Math.min(safeMax, playerTile + (dir * offsetTiles)));

        int secondaryGapCenter = (primaryGapCenter < midTile) ? Math.min(safeMax, primaryGapCenter + 8 + random.nextInt(3)) : Math.max(safeMin, primaryGapCenter - 8 - random.nextInt(3));

        double dropSpeed = 2.85 * SCALE;
        for (int tx = minTile; tx <= maxTile; tx++) {
            if (Math.abs(tx - primaryGapCenter) <= 1) {
                if (tx == primaryGapCenter && volleyNumber % 2 == 1) {
                    int goldX = tx * TILES_SIZE + (TILES_SIZE / 2);
                    ProjectileFactory.createCelestialGoldenSkyDropOrb(goldX, baseSkyY, floorY, dropSpeed * 0.85);
                }
                continue;
            }
            if (Math.abs(tx - secondaryGapCenter) <= 1 && Math.abs(tx - playerTile) > 1) continue;

            int jitterY = random.nextInt((int) (12 * SCALE));
            int orbX = tx * TILES_SIZE + (TILES_SIZE / 2);
            ProjectileFactory.createCelestialSkyDropOrb(orbX, baseSkyY + jitterY, floorY, dropSpeed);
        }
        volleyNumber++;
    }

    private void updateHorizontalSideWallStage() {
        if (volleyTimer != 15 && volleyTimer % 215 != 0) return;

        int[][] lvlData = roric.getLevelDataForAI();
        if (lvlData == null) return;
        roric.getAudioHandler().playOrbVolley();

        double centerX = (lvlData.length * TILES_SIZE) * 0.5;
        double floorY = getGroundY(centerX, 5.0 * TILES_SIZE, lvlData);
        int leftX = (int) (0.5 * TILES_SIZE);
        int rightX = (int) ((lvlData.length - 0.5) * TILES_SIZE);
        double fastVx = 2.35 * SCALE;

        int pattern = volleyNumber % 3;
        boolean fromLeft = (volleyNumber % 2 == 0);
        int startX = fromLeft ? leftX : rightX;
        double vx = fromLeft ? fastVx : -fastVx;

        if (pattern == 0) {
            for (int i = 0; i < 3; i++) {
                int y = (int) (floorY - (12 + i * 20) * SCALE);
                ProjectileFactory.createCelestialSideWallOrb(leftX, y, fastVx * 0.90);
                ProjectileFactory.createCelestialSideWallOrb(rightX, y, -fastVx * 0.72);
            }
        }
        else if (pattern == 1) {
            for (int i = 0; i < 6; i++) {
                int y = (int) (floorY - (12 + i * 22) * SCALE);
                ProjectileFactory.createCelestialDashWallOrb(startX, y, vx * 0.92);
            }
        }
        else {
            for (int i = 0; i < 4; i++) {
                int yHigh = (int) (floorY - (62 + i * 20) * SCALE);
                ProjectileFactory.createCelestialSideWallOrb(startX, yHigh, vx);
            }
            int oppX = fromLeft ? rightX : leftX;
            double oppVx = fromLeft ? -fastVx * 0.82 : fastVx * 0.82;
            ProjectileFactory.createCelestialSideWallOrb(oppX, (int) (floorY - 12 * SCALE), oppVx);
            ProjectileFactory.createCelestialSideWallOrb(oppX, (int) (floorY - 30 * SCALE), oppVx);
        }
        volleyNumber++;
    }

    private void updateClassicCelestialVortexStage() {
        if (volleyTimer >= 27) {
            volleyTimer = 0;
            if (volleyNumber % 3 == 0) {
                roric.getAudioHandler().playOrbVolley();
            }
            int arms = 5;
            double baseDeg = (volleyNumber * 15.0) % 360.0;
            boolean spawnGoldThisPulse = (volleyNumber % 4 == 2);
            boolean goldSpawned = false;

            for (int i = 0; i < arms; i++) {
                double deg = (baseDeg + i * (360.0 / arms)) % 360.0;
                boolean isDownwardArm = (deg >= 25.0 && deg <= 155.0);
                boolean isGolden = spawnGoldThisPulse && !goldSpawned && isDownwardArm;
                if (isGolden) goldSpawned = true;

                ProjectileFactory.createCelestialOrb(roric, Math.toRadians(deg), isGolden, 0.85);
            }
            volleyNumber++;
        }
    }

    public void prepareBridgeBeat(int beatIndex, int[][] levelData, Player player, EnemyManager enemyManager) {
        if (levelData == null || player == null) return;
        this.currentBridgeBeat = beatIndex;
        this.bridgeVanishTimer = 0;
        roric.setVisible(true);

        double arenaW = levelData.length * TILES_SIZE;
        double groundY = getGroundY(arenaW * 0.5, 4.0 * TILES_SIZE, levelData);
        double floorStandY = groundY - roric.getHitBox().height - 1;
        double highSkyY = Math.max(TILES_SIZE * 2.4, floorStandY - (4.8 * TILES_SIZE));

        double leftGroundX = 3.2 * TILES_SIZE;
        double rightGroundX = (levelData.length - 4.6) * TILES_SIZE;
        double leftSkyX = 5.2 * TILES_SIZE;
        double rightSkyX = (levelData.length - 6.6) * TILES_SIZE;
        double centerSkyX = arenaW * 0.5 - roric.getHitBox().width * 0.5;

        double targetX;
        double targetY = floorStandY;
        bridgeHovering = false;

        switch (beatIndex) {
            case 0 -> targetX = leftGroundX;
            case 1 -> targetX = rightGroundX;
            case 2, 6 -> {
                targetX = leftSkyX;
                targetY = highSkyY;
                bridgeHovering = true;
            }
            case 3 -> targetX = leftGroundX;
            case 4, 8 -> {
                targetX = rightSkyX;
                targetY = highSkyY;
                bridgeHovering = true;
            }
            case 5 -> targetX = rightGroundX;
            case 7 -> targetX = leftGroundX;
            default -> {
                targetX = centerSkyX;
                targetY = highSkyY - (0.3 * TILES_SIZE);
                bridgeHovering = true;
            }
        }

        performTeleport(targetX, targetY);
        roric.setInAir(bridgeHovering);
        roric.setAirSpeed(0);
        roric.setXSpeed(0);
        targetPlayer(player);
        roric.setState(RoricState.ARROW_ATTACK);
        roric.setCinematicPose(bridgeHovering ? Anim.SPELL_2 : Anim.ATTACK_2, bridgeHovering ? 5 : 7, roric.getDirection(), bridgeHovering);

        lockedBridgeAimAngle = computeBridgeAimAngle(player);
        roric.setSniperTelegraph(true, lockedBridgeAimAngle, 0.08f);

        if (enemyManager != null) {
            if (beatIndex == 3) {
                spawnAerialSniperCloneAt((int) rightSkyX, (int) highSkyY, enemyManager);
            }
            else if (beatIndex == 7) {
                spawnAerialSniperCloneAt((int) centerSkyX, (int) (highSkyY - 0.3 * TILES_SIZE), enemyManager);
            }
            else if (beatIndex == 9) {
                spawnAerialSniperCloneAt((int) leftSkyX, (int) highSkyY, enemyManager);
                spawnAerialSniperCloneAt((int) rightSkyX, (int) highSkyY, enemyManager);
            }
        }
    }

    private void spawnAerialSniperCloneAt(int skyX, int skyY, EnemyManager enemyManager) {
        roric.getAudioHandler().playCloneSummon();
        EventBus.getInstance().publish(new RoricCloneEvent(new Point(skyX, skyY)));
        enemyManager.spawnRoricSniperClone(skyX, skyY);
    }

    public void updateBridgeAimProgress(float progress, Player player) {
        if (!roric.isSniperTelegraphActive() || player == null) return;
        if (progress < 0.72f) {
            lockedBridgeAimAngle = computeBridgeAimAngle(player);
        }
        roric.setSniperTelegraph(true, lockedBridgeAimAngle, progress);
    }

    public void fireBridgeBeat(int beatIndex, int[][] levelData, Player player, EnemyManager enemyManager) {
        if (levelData == null || player == null) return;
        this.currentBridgeBeat = beatIndex;
        roric.setSniperTelegraph(false, 0.0, 0.0f);
        roric.getAudioHandler().playSniperShot();

        if (bridgeHovering) {
            ProjectileFactory.createRoricSniperAngledArrow(roric, lockedBridgeAimAngle);
            roric.setCinematicPose(Anim.SPELL_2, 6, roric.getDirection(), true);
            this.bridgeVanishTimer = 18;
        }
        else {
            ProjectileFactory.createRoricArrow(roric, 1.75, RoricArrow.Mode.SNIPER);
            roric.setCinematicPose(Anim.ATTACK_2, 9, roric.getDirection(), false);
        }

        if (enemyManager != null) {
            enemyManager.fireAllSniperClones();
        }
    }

    private double computeBridgeAimAngle(Player player) {
        if (bridgeHovering) {
            return Math.atan2(player.getHitBox().getCenterY() - roric.getHitBox().getCenterY(), player.getHitBox().getCenterX() - roric.getHitBox().getCenterX());
        }
        return (roric.getDirection() == Direction.LEFT) ? Math.PI : 0.0;
    }

    private void handleCooldownState() {
        if (roric.getCooldown()[0] <= 0) roric.setState(RoricState.IDLE);
    }

    private void startSkyfallBarrage() {
        roric.setVisible(false);
        skyfallBeamCount = 0;
        skyfallBeamTimer = 0;
        roric.setAttackCooldown(6);
    }

    /**
     * Initiates the Celestial Rain attack by moving Roric to the center of the arena.
     */
    public void startCelestialRain(int[][] levelData) {
        bridgeHovering = false;
        bridgeVanishTimer = 0;
        lastStormStage = 1;
        roric.setVisible(true);
        roric.setSniperTelegraph(false, 0.0, 0.0f);
        roric.getHitBox().x = (levelData.length * TILES_SIZE) / 2.0 - (roric.getHitBox().width / 2.0);
        roric.getHitBox().y = 3.4 * TILES_SIZE;
        roric.setInAir(true);
        roric.setAirSpeed(0);
        roric.setXSpeed(0);
        roric.setState(RoricState.CELESTIAL_RAIN);
        roric.setEnemyAction(Anim.IDLE);
        celestialRainTimer = 0;
        volleyTimer = 0;
        volleyNumber = 0;
        EventBus.getInstance().publish(new RoricEffectEvent(roric, RoricEffectEvent.RoricEffectType.CELESTIAL_RAIN_START));
    }

    private void stopCelestialRain() {
        roric.setState(RoricState.IDLE);
        roric.setEnemyAction(Anim.IDLE);
        roric.setAttackCooldown(RORIC_IDLE_COOLDOWN * phaseManager.getCooldownModifier());
        EventBus.getInstance().publish(new RoricEffectEvent(roric, RoricEffectEvent.RoricEffectType.CELESTIAL_RAIN_END));
    }

    private boolean isPlayerInBlindSpot(Player player) {
        double dx = Math.abs(player.getHitBox().getCenterX() - roric.getHitBox().getCenterX());
        double dy = player.getHitBox().getCenterY() - roric.getHitBox().getCenterY();
        return (dy > 0 && (dx / dy) < Math.tan(Math.toRadians(30)));
    }

    private boolean canDashTo(double targetX, int[][] levelData) {
        return canMoveHere(targetX, roric.getHitBox().y, roric.getHitBox().width, roric.getHitBox().height, levelData);
    }

    private void targetPlayer(Player player) {
        if (player.getHitBox().getCenterX() < roric.getHitBox().getCenterX()) {
            roric.setDirection(Direction.LEFT);
        }
        else {
            roric.setDirection(Direction.RIGHT);
        }
    }

    public void finishAnimation() {
        if (phaseManager.getCurrentPhase() == RoricPhaseManager.RoricPhase.BRIDGE) {
            roric.setAttackCheck(false);
            if (bridgeHovering) {
                if (currentBridgeBeat >= 9) {
                    roric.setCinematicPose(Anim.IDLE, 0, Direction.LEFT, true);
                }
                else roric.setVisible(false);
            }
            else roric.setEnemyAction(Anim.IDLE);
            return;
        }

        if (roric.getState() == RoricState.ARROW_RAIN) {
            SpellManager spellManager = roric.getSpellManager();
            if (spellManager != null) {
                roric.getAudioHandler().playArrowRain();
                spellManager.activateArrowRain();
                spellManager.stopArrowRainTelegraph();
            }
        }

        roric.setAttackCheck(false);
        roric.setAnimIndex(0);

        if (roric.getState() == RoricState.AERIAL_ATTACK || roric.getState() == RoricState.REPOSITIONING) {
            isFloating = false;
            roric.setState(RoricState.JUMPING);
            roric.setEnemyAction(Anim.JUMP_FALL);
            roric.setAnimIndex(9);
        }
        else {
            roric.setState(RoricState.IDLE);
            roric.setEnemyAction(Anim.IDLE);
            roric.setAttackCooldown(RORIC_IDLE_COOLDOWN * phaseManager.getCooldownModifier());
        }
    }

    private void teleport(int[][] levelData, Player player, int tiles) {
        teleportCloseToPlayer(levelData, player, tiles);
    }

    private void teleportCloseToPlayer(int[][] levelData, Player player, double tiles) {
        double playerX = player.getHitBox().x;
        double rightTeleport = playerX + tiles * TILES_SIZE;
        double leftTeleport = playerX - tiles * TILES_SIZE;
        int k = random.nextInt(2);

        double targetX = roric.getHitBox().x;
        if (k == 0 && canMoveHere(rightTeleport, roric.getHitBox().y, roric.getHitBox().width, roric.getHitBox().height, levelData))
            targetX = rightTeleport;
        else if (canMoveHere(leftTeleport, roric.getHitBox().y, roric.getHitBox().width, roric.getHitBox().height, levelData))
            targetX = leftTeleport;

        performTeleport(targetX, roric.getHitBox().y);
        roric.setDirection((playerX < roric.getHitBox().x) ? Direction.LEFT : Direction.RIGHT);
    }

    /**
     * Teleports Roric to a strategic, semi-random location on either the left or right side of the arena.
     * <p>
     * This method implements tactical repositioning. It first randomly selects a target side (left or right).
     * It then calculates a potential teleport location within that side's safe zone.
     * To prevent Roric from teleporting directly onto the player, it checks if this location is too close. If it is,
     * Roric will forcefully teleport to the *other* side of the arena instead. This ensures the player
     * always has a minimum amount of space to react, making the attack feel fair but unpredictable.
     */
    public void teleportToSide() {
        int[][] levelData = roric.getLevelDataForAI();
        Player player = roric.getCurrentPlayerTarget();
        if (levelData == null || player == null) return;

        int levelWidthInTiles = levelData.length;
        int centerTile = levelWidthInTiles / 2;
        int leftZoneStart = ARENA_EDGE_BUFFER_TILES;
        int leftZoneEnd = centerTile - ARENA_CENTER_BUFFER_TILES;
        int rightZoneStart = centerTile + ARENA_CENTER_BUFFER_TILES;
        int rightZoneEnd = levelWidthInTiles - ARENA_EDGE_BUFFER_TILES;

        boolean tryRightSideFirst = random.nextBoolean();
        double potentialTargetX = tryRightSideFirst ? calcRandomXInZone(rightZoneStart, rightZoneEnd) : calcRandomXInZone(leftZoneStart, leftZoneEnd);

        boolean finalGoToRight = tryRightSideFirst;
        double distance = Math.abs(player.getHitBox().getCenterX() - potentialTargetX);
        if (distance < MIN_DISTANCE_AFTER_TELEPORT) finalGoToRight = !tryRightSideFirst;

        double finalTargetX = finalGoToRight ? calcRandomXInZone(rightZoneStart, rightZoneEnd) : calcRandomXInZone(leftZoneStart, leftZoneEnd);

        performTeleport(finalTargetX, roric.getHitBox().y);
        targetPlayer(player);
    }

    /**
     * Calculates a random horizontal pixel coordinate within a specified tile-based zone.
     *
     * @param startTile The starting tile index of the zone (inclusive).
     * @param endTile   The ending tile index of the zone (inclusive).
     * @return A random double value representing the x-coordinate in pixels.
     */
    private double calcRandomXInZone(int startTile, int endTile) {
        int range = endTile - startTile;
        if (range <= 0) return startTile * TILES_SIZE;
        int randomTile = startTile + random.nextInt(range);
        return randomTile * TILES_SIZE;
    }

    private void performTeleport(double newX, double newY) {
        int[][] levelData = roric.getLevelDataForAI();
        if (levelData != null) {
            double minX = 3 * TILES_SIZE;
            double maxX = (levelData.length - 4) * TILES_SIZE;
            newX = Math.max(minX, Math.min(newX, maxX));
        }

        roric.getAudioHandler().playTeleport();
        if (roric.isVisible() && phaseManager.getCurrentPhase() != RoricPhaseManager.RoricPhase.BRIDGE) {
            EventBus.getInstance().publish(new RoricTeleportEvent(new Point((int) roric.getHitBox().getCenterX(), (int) roric.getHitBox().getCenterY()), false));
        }
        roric.getHitBox().x = newX;
        roric.getHitBox().y = newY;
        EventBus.getInstance().publish(new RoricTeleportEvent(new Point((int) roric.getHitBox().getCenterX(), (int) roric.getHitBox().getCenterY()), true));
    }

    public boolean onLanding() {
        this.aerialAttackPerformedThisJump = false;
        this.isFloating = false;
        this.bridgeHovering = false;

        EventBus.getInstance().publish(new RoricEffectEvent(roric, RoricEffectEvent.RoricEffectType.LAND));

        if (queuedActionAfterJump != null) {
            Player player = roric.getCurrentPlayerTarget();
            if (player != null) targetPlayer(player);
            roric.setState(queuedActionAfterJump);
            switch (queuedActionAfterJump) {
                case BEAM_ATTACK -> roric.setEnemyAction(Anim.SPELL_1);
                case ARROW_RAIN -> {
                    roric.setEnemyAction(Anim.SPELL_3);
                    roric.getSpellManager().startArrowRainTelegraph(player);
                }
                case ARROW_ATTACK -> roric.setEnemyAction(Anim.ATTACK_2);
                default -> {}
            }
            queuedActionAfterJump = null;
            return true;
        }
        return false;
    }

    /**
     * Forces Roric to immediately stop his current action and return to an idle state.
     * This is crucial for clean phase transitions.
     */
    public void interruptAndIdle() {
        isFloating = false;
        isRepositioning = false;
        bridgeHovering = false;
        bridgeVanishTimer = 0;
        roric.setSniperTelegraph(false, 0.0, 0.0f);
        roric.setAttackCheck(false);
        skyfallBeamCount = 0;
        celestialRainTimer = 0;
        twinOrbVanishTimer = 0;

        if (roric.getSpellManager() != null) {
            roric.getSpellManager().stopArrowRainTelegraph();
        }
        roric.setState(RoricState.COOLDOWN);
        roric.setEnemyAction(Anim.IDLE);
        if (phaseManager.getCurrentPhase() == RoricPhaseManager.RoricPhase.FINALE) {
            int[][] lvlData = roric.getLevelDataForAI();
            if (lvlData != null) {
                double groundY = getGroundY(roric.getHitBox().getCenterX(), 4.0 * TILES_SIZE, lvlData);
                roric.getHitBox().y = groundY - roric.getHitBox().height - 1;
                roric.setInAir(false);
                roric.setAirSpeed(0);
            }
            roric.setAttackCooldown(2.0);
        }
        else roric.setAttackCooldown(0);
        roric.setVisible(true);
    }

    /**
     * Initiates Roric's scripted opening attack sequence.
     * This method is called once at the very beginning of the fight.
     *
     * @param player The player to target.
     */
    public void startOpeningAttack(Player player) {
        int[][] levelData = roric.getLevelDataForAI();
        double centerX = (levelData.length * TILES_SIZE) / 2.0;
        double startY = roric.getHitBox().y;
        performTeleport(centerX, startY);
        targetPlayer(player);
        roric.setState(RoricState.BEAM_ATTACK);
        roric.setEnemyAction(Anim.SPELL_1);
        beamFiredThisAttack = false;
        beamChargeEventPublished = false;
    }

    public void reset() {
        isFloating = false;
        isRepositioning = false;
        bridgeHovering = false;
        bridgeVanishTimer = 0;
        currentBridgeBeat = 0;
        lastStormStage = 1;
        aerialAttackPerformedThisJump = false;
        skyfallBeamCount = 0;
        skyfallBeamTimer = 0;
        celestialRainTimer = 0;
        volleyTimer = 0;
        volleyNumber = 0;
        twinOrbVanishTimer = 0;
        bladeStrikeSoundPlayed = false;
        assaultBarrageTrigger = false;
        introTetherTrigger = false;
        roric.setSniperTelegraph(false, 0.0, 0.0f);
        roric.setVisible(true);
        queuedActionAfterJump = null;
    }

    public boolean isFloating() {
        return isFloating || bridgeHovering;
    }
}