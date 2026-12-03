package platformer.engine.core.initializer;

import platformer.engine.core.GameClock;
import platformer.engine.core.GameContext;
import platformer.engine.event.events.combat.BossDefeatedEvent;
import platformer.engine.event.events.combat.ClashRequestedEvent;
import platformer.engine.event.events.combat.EnemyDefeatedEvent;
import platformer.engine.event.events.combat.FightInitiatedEvent;
import platformer.engine.event.events.progression.ItemPurchasedEvent;
import platformer.engine.event.events.progression.PerkUnlockedEvent;
import platformer.engine.event.events.world.CrateDestroyedEvent;
import platformer.engine.event.events.world.JumpPadLaunchedEvent;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.effects.HitStopEvent;
import platformer.engine.event.events.effects.ScreenShakeEvent;
import platformer.engine.event.events.boss.lancer.LancerAuraEvent;
import platformer.engine.event.events.boss.lancer.LancerDashSlashEvent;
import platformer.engine.event.events.boss.lancer.LancerTeleportEvent;
import platformer.engine.event.events.boss.roric.RoricBarrageRequestedEvent;
import platformer.engine.event.events.boss.roric.RoricCloneEvent;
import platformer.engine.event.events.boss.roric.RoricEffectEvent;
import platformer.engine.event.events.boss.roric.RoricPhaseChangeEvent;
import platformer.engine.event.events.boss.roric.RoricTeleportEvent;
import platformer.engine.event.events.ui.GamePausedEvent;
import platformer.engine.event.events.ui.GameResumedEvent;
import platformer.engine.event.events.ui.OverlayChangeEvent;
import platformer.engine.event.handlers.GameFlowEventHandler;
import platformer.engine.event.handlers.LancerEventHandler;
import platformer.engine.event.handlers.RoricEventHandler;
import platformer.engine.event.handlers.WorldFeedbackEventHandler;
import platformer.engine.event.handlers.QuestSystemListener;
import platformer.gameplay.combat.CombatSequenceManager;
import platformer.world.cutscene.CutsceneManager;
import platformer.world.dialogue.DialogueManager;
import platformer.vfx.EffectManager;
import platformer.vfx.weather.RainManager;
import platformer.vfx.ScreenEffectsManager;
import platformer.vfx.TimeCycleManager;
import platformer.vfx.decorations.DecorationEffectManager;
import platformer.vfx.lighting.LightManager;
import platformer.vfx.weather.WeatherManager;
import platformer.gameplay.entities.enemies.EnemyManager;
import platformer.world.objects.ObjectManager;
import platformer.world.levels.LevelManager;
import platformer.world.levels.interior.InteriorManager;
import platformer.world.minimap.MinimapManager;
import platformer.gameplay.perks.PerksManager;
import platformer.gameplay.projectiles.ProjectileFactory;
import platformer.gameplay.projectiles.ProjectileManager;
import platformer.world.quests.QuestManager;
import platformer.gameplay.spells.SpellManager;
import platformer.world.tutorial.TutorialManager;
import platformer.world.state.WorldMemoryManager;
import platformer.world.state.WorldTransitionCoordinator;
import platformer.platform.service.multiplayer.MultiplayerManager;
import platformer.engine.state.types.GameState;

/**
 * Handles the creation and wiring of all core game systems.
 * <p>
 * Its primary responsibility is to instantiate all game managers, inject their dependencies, and register all necessary event listeners with {@link EventBus}.
 * The final result is a fully configured {@link GameContext} object that contains the entire operational object graph for the game world.
 *
 * @see GameState
 * @see GameContext
 */
public class GameInitializer {

    /**
     * Creates and configures all major game managers, wires their dependencies, and registers global event listeners.
     *
     * @param gameState The main game state instance, providing a link back for context-aware systems.
     * @param screenEffectsManager The screen effects manager, which is created early and needs to be passed in.
     * @return A fully initialized {@link GameContext} object containing references to all created game systems.
     */
    public static GameContext initialize(GameState gameState, ScreenEffectsManager screenEffectsManager) {
        Logger.getInstance().notify("Initializing game systems...", Message.INFORMATION);
        GameContext context = new GameContext();
        context.setGameState(gameState);

        // Context Setup
        context.setGameClock(new GameClock());
        context.setPerksManager(new PerksManager());
        context.setQuestManager(new QuestManager());
        context.setTutorialManager(new TutorialManager());
        context.setDialogueManager(new DialogueManager());
        context.setLevelManager(new LevelManager());
        context.setInteriorManager(new InteriorManager());
        context.setEffectManager(new EffectManager());
        context.setRainManager(new RainManager());
        context.setEnemyManager(new EnemyManager());
        context.setObjectManager(new ObjectManager());
        context.setProjectileManager(new ProjectileManager());
        context.setSpellManager(new SpellManager());
        context.setLightManager(new LightManager());
        context.setTimeCycleManager(new TimeCycleManager());
        context.setMinimapManager(new MinimapManager());
        context.setOverlayManager(gameState.getOverlayManager());
        context.setMultiplayerManager(new MultiplayerManager());
        context.setWorldMemoryManager(new WorldMemoryManager());
        context.setCutsceneManager(new CutsceneManager());
        context.setCamera(gameState.getCamera());
        context.setScreenEffectsManager(screenEffectsManager);
        context.setWorldTransitionCoordinator(new WorldTransitionCoordinator());
        context.setDecorationEffectManager(new DecorationEffectManager());
        context.setWeatherManager(new WeatherManager());
        context.setCombatSequenceManager(new CombatSequenceManager());

        // Dependency Injection
        context.getPerksManager().wire(context);
        context.getQuestManager().wire(context);
        context.getDialogueManager().wire(context);
        context.getLevelManager().wire(context);
        context.getInteriorManager().wire(context);
        context.getMinimapManager().wire(context);
        context.getObjectManager().wire(context);
        context.getEnemyManager().wire(context);
        context.getProjectileManager().wire(context);
        context.getSpellManager().wire(context);
        context.getLightManager().wire(context);
        context.getWorldMemoryManager().wire(context);
        context.getCutsceneManager().wire(context);
        context.getWorldTransitionCoordinator().wire(context);
        context.getDecorationEffectManager().wire(context);
        context.getCombatSequenceManager().wire(context);
        context.getWeatherManager().wire(context);
        context.getEffectManager().wire(context);
        context.getRainManager().wire(context);

        ProjectileFactory.init(context.getProjectileManager());
        context.getEnemyManager().injectScreenEffectsManager(screenEffectsManager);
        initEventListeners(context, gameState, screenEffectsManager);

        Logger.getInstance().notify("Game systems initialized successfully.", Message.INFORMATION);
        return context;
    }

    /**
     * Sets up the global event handling by registering various listeners and handlers with the central {@link EventBus}.
     */
    private static void initEventListeners(GameContext context, GameState gameState, ScreenEffectsManager screenEffectsManager) {
        EventBus eventBus = EventBus.getInstance();

        // UI & Overlay Listeners
        eventBus.register(OverlayChangeEvent.class, context.getOverlayManager()::onOverlayChange);

        // Pause & Resume Listeners
        eventBus.register(GamePausedEvent.class, gameState::onGamePaused);
        eventBus.register(GameResumedEvent.class, gameState::onGameResumed);

        // Quest Listeners
        QuestSystemListener questListener = new QuestSystemListener(context.getQuestManager());
        eventBus.register(EnemyDefeatedEvent.class, questListener::onEnemyDefeated);
        eventBus.register(CrateDestroyedEvent.class, questListener::onCrateDestroyed);
        eventBus.register(PerkUnlockedEvent.class, questListener::onPerkUnlocked);
        eventBus.register(ItemPurchasedEvent.class, questListener::onItemPurchased);

        // Lancer Event Handler
        LancerEventHandler lancerHandler = new LancerEventHandler(context);
        eventBus.register(LancerTeleportEvent.class, lancerHandler::onLancerTeleport);
        eventBus.register(LancerAuraEvent.class, lancerHandler::onLancerAura);
        eventBus.register(LancerDashSlashEvent.class, lancerHandler::onLancerDashSlash);
        eventBus.register(ScreenShakeEvent.class, lancerHandler::onScreenShake);
        eventBus.register(EnemyDefeatedEvent.class, lancerHandler::onEnemyDefeated);
        eventBus.register(ClashRequestedEvent.class, context.getCombatSequenceManager()::onClashRequested);

        // Roric Event Handler
        RoricEventHandler roricHandler = new RoricEventHandler(context);
        eventBus.register(RoricPhaseChangeEvent.class, roricHandler::onPhaseChange);
        eventBus.register(RoricTeleportEvent.class, roricHandler::onRoricTeleport);
        eventBus.register(RoricCloneEvent.class, roricHandler::onRoricClone);
        eventBus.register(RoricEffectEvent.class, roricHandler::onRoricEffect);
        eventBus.register(RoricBarrageRequestedEvent.class, context.getCombatSequenceManager()::onRoricBarrageRequested);

        // Game Flow Event Handler
        GameFlowEventHandler gameFlowManager = new GameFlowEventHandler(context);
        eventBus.register(FightInitiatedEvent.class, gameFlowManager::onFightInitiated);
        eventBus.register(BossDefeatedEvent.class, gameFlowManager::onBossDefeated);
        eventBus.register(EnemyDefeatedEvent.class, gameFlowManager::onEnemyDefeated);

        // World Feedback Handler
        WorldFeedbackEventHandler worldFeedbackHandler = new WorldFeedbackEventHandler(context);
        eventBus.register(JumpPadLaunchedEvent.class, worldFeedbackHandler::onJumpPadLaunched);

        // Effects
        eventBus.register(HitStopEvent.class, e -> screenEffectsManager.triggerHitStop(e.frames()));

        // Register handlers for continuous updates
        gameState.getEventHandlers().add(roricHandler);
    }
}