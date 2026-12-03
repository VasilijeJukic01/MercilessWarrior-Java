package platformer.engine.state.types;

import lombok.Getter;
import lombok.Setter;
import platformer.engine.audio.Audio;
import platformer.engine.controller.GameStateController;
import platformer.engine.core.Account;
import platformer.engine.core.Framework;
import platformer.engine.core.Game;
import platformer.engine.core.GameContext;
import platformer.engine.core.config.GameLaunchConfig;
import platformer.engine.core.initializer.GameInitializer;
import platformer.engine.core.mode.GameMode;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.engine.event.EventHandler;
import platformer.engine.event.events.ui.GamePausedEvent;
import platformer.engine.event.events.ui.GameResumedEvent;
import platformer.vfx.effects.ScreenEffectsManager;
import platformer.gameplay.entities.player.Player;
import platformer.world.gameObjects.ObjectManager;
import platformer.world.levels.LevelManager;
import platformer.world.state.GameFlowManager;
import platformer.world.state.GameWorld;
import platformer.world.state.MultiplayerHandler;
import platformer.engine.state.AbstractState;
import platformer.engine.state.State;
import platformer.platform.storage.OfflineStorageStrategy;
import platformer.platform.storage.StorageStrategy;
import platformer.ui.overlays.OverlayManager;
import platformer.ui.overlays.hud.BossInterface;
import platformer.ui.transition.TransitionManager;
import platformer.engine.view.Camera;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * The central state for active gameplay, serving as the main hub for all in-game systems and interactions.
 */
@Getter
public class GameState extends AbstractState implements State {

    private final GameContext context;
    private final GameWorld world;
    private final GameFlowManager flowManager;
    private final MultiplayerHandler multiplayerHandler;
    private final Camera camera;
    private final GameStateController stateController;
    private final ScreenEffectsManager screenEffectsManager;
    private final TransitionManager transitionManager;

    private final List<EventHandler> eventHandlers = new ArrayList<>();
    private final OverlayManager overlayManager;

    private PlayingState state;
    private final BossInterface bossInterface;

    private boolean isMultiplayer;
    @Setter private boolean isRespawning;
    @Setter private boolean isDarkPhase;

    // Input safety lock after transitions/rests
    private int inputLockTicks = 0;

    // Debug
    private long lastUpdateErrorLogMs = 0;

    public GameState(Game game) {
        super(game);
        this.screenEffectsManager = new ScreenEffectsManager(game);
        this.overlayManager = new OverlayManager(this);
        this.bossInterface = new BossInterface();
        this.transitionManager = new TransitionManager();
        this.camera = new Camera(0, 0);

        this.context = GameInitializer.initialize(this, screenEffectsManager);
        this.overlayManager.wire(context);

        this.world = new GameWorld(context);
        this.flowManager = new GameFlowManager(context);
        this.multiplayerHandler = new MultiplayerHandler(context);
        this.stateController = new GameStateController(context);

        loadFromDatabase();
        camera.updateLevelBounds(getLevelManager().getCurrentLevel());
        camera.snapToPlayer(getPlayer());
    }

    private void loadFromDatabase() {
        context.getPerksManager().loadUnlockedPerks(Framework.getInstance().getAccount().getPerks());
    }

    @Override
    public synchronized void update() {
        if (inputLockTicks > 0) inputLockTicks--;
        screenEffectsManager.update();
        flowManager.update();
        transitionManager.update();

        if (isMultiplayer) multiplayerHandler.update();

        if (state != null && state != PlayingState.DIALOGUE && state != PlayingState.DYING) {
            overlayManager.update(state);
        }
        else if (state == PlayingState.DYING) {
            getPlayer().update();
            context.getEffectManager().update();
        }
        else {
            if (!screenEffectsManager.isHitStopActive()) {
                handleGameState();
            }
        }
        if (state == PlayingState.DIALOGUE) overlayManager.update(PlayingState.DIALOGUE);
    }

    private void handleGameState() {
        try {
            eventHandlers.forEach(EventHandler::continuousUpdate);
            world.update();
            context.getMinimapManager().update();
            camera.update(getPlayer());
            overlayManager.update(state);
            context.getCutsceneManager().update();
        }
        catch (Exception e) {
            long now = System.currentTimeMillis();
            if (now - lastUpdateErrorLogMs >= 1000) {
                lastUpdateErrorLogMs = now;
                Logger.getInstance().notify("Game update error: " + e.getMessage(), Message.ERROR);
            }
        }
    }

    @Override
    public void render(Graphics g) {
        Graphics2D g2d = (Graphics2D) g;
        screenEffectsManager.beginFrame(g2d);
        world.render(g2d, camera.getXOffset(), camera.getYOffset(), isDarkPhase);
        if (isMultiplayer) multiplayerHandler.render(g, camera.getXOffset(), camera.getYOffset());
        screenEffectsManager.renderFlash(g2d);
        if (!isCinematicHudHidden()) {
            getPlayer().getPlayerDataManager().getUserInterface().render(g);
        }
        screenEffectsManager.renderCutsceneEffects(g2d);
        overlayManager.render(g);
        transitionManager.render(g);
    }

    @Override
    public void enter() {
        Audio.getInstance().getAudioPlayer().setLevelSong();
        initializeMultiplayerSession();
    }

    @Override
    public void exit() {
        if (isMultiplayer) context.getMultiplayerManager().disconnect();
        Audio.getInstance().getAudioPlayer().stopSong();
        Audio.getInstance().getAudioPlayer().stopAmbience();
    }

    private void initializeMultiplayerSession() {
        GameLaunchConfig config = Framework.getInstance().getLaunchConfig();
        this.isMultiplayer = config.gameMode() != GameMode.SINGLE_PLAYER;

        if (!isMultiplayer) return;

        String username = config.username();
        switch (config.gameMode()) {
            case MULTIPLAYER_HOST:
                context.getMultiplayerManager().hostSession(username);
                break;
            case MULTIPLAYER_CLIENT:
                config.sessionIdToJoin().ifPresent(id -> context.getMultiplayerManager().joinSession(id, username));
                break;
        }
    }

    public void refreshPlayerDataFromAccount() {
        Account currentAccount = Framework.getInstance().getAccount();
        getPlayer().getPlayerDataManager().refreshFromAccount(currentAccount);
    }

    private void resetTransientUiAndHandlers() {
        state = null;
        isDarkPhase = false;
        bossInterface.reset();
        overlayManager.reset();
        eventHandlers.forEach(EventHandler::reset);
        context.getCutsceneManager().reset();
    }

    /**
     * Hydrates all persistent progression from the active Account and places the player at their saved totem.
     */
    public synchronized void reloadSave() {
        StorageStrategy strategy = Framework.getInstance().getStorageStrategy();
        if (strategy instanceof OfflineStorageStrategy offlineStrategy) {
            offlineStrategy.loadLocalData();
        }

        Account account = Framework.getInstance().getAccount();
        getPlayer().activateMinimap(false);
        getPlayer().getStats().reset();
        context.getPerksManager().reset();
        context.getDialogueManager().resetDialogues();
        context.getLevelManager().resetAllCachedLevels();
        context.getInteriorManager().resetAllCachedInteriors();

        context.getWorldMemoryManager().loadFromAccount(account.getWorldFlags());
        context.getQuestManager().loadFromAccount(account.getQuests());
        getPlayer().getPlayerDataManager().loadPlayerData();
        getPlayer().getInventory().fillItems(account.getItems());
        context.getPerksManager().loadUnlockedPerks(account.getPerks());
        context.getMinimapManager().loadExplorationData(account.getExplorationData());

        int savedSpawn = account.getSpawn();
        if (savedSpawn >= 0) {
            context.getWorldMemoryManager().unlockTotem(savedSpawn);
        }

        resetTransientUiAndHandlers();
        world.clearTransientEffects();
        context.getTimeCycleManager().setGameTime(account.getGameTime());
        context.getWorldTransitionCoordinator().loadSavedRoom(savedSpawn);
    }

    /**
     * Resets transient combat and world state for retrying or respawning in the current room.
     */
    @Override
    public synchronized void reset() {
        resetTransientUiAndHandlers();
        world.reset();
        if (!isRespawning) context.getMinimapManager().reset();
        isRespawning = false;
        camera.snapToPlayer(getPlayer());
    }

    @Override
    public void mouseClicked(MouseEvent e) {
        stateController.mouseClicked(e);
    }

    @Override
    public void mousePressed(MouseEvent e) {
        stateController.mousePressed(e);
    }

    @Override
    public void mouseReleased(MouseEvent e) {
        stateController.mouseReleased(e);
    }

    @Override
    public void mouseMoved(MouseEvent e) {
        stateController.mouseMoved(e);
    }

    @Override
    public void mouseDragged(MouseEvent e) {
        stateController.mouseDragged(e);
    }

    @Override
    public void keyPressed(KeyEvent e) {
        if (inputLockTicks > 0 || transitionManager.isActive()) return;
        if (context.getCutsceneManager().isActive() && state != PlayingState.DIALOGUE) return;
        if (isMultiplayer && overlayManager.getChatOverlay().isActive()) {
            overlayManager.getChatOverlay().keyPressed(e);
            return;
        }
        if (state != null) overlayManager.keyPressed(e);
        stateController.keyPressed(e, state);
    }

    @Override
    public void keyReleased(KeyEvent e) {
        if (inputLockTicks > 0 || transitionManager.isActive()) return;
        if (context.getCutsceneManager().isActive() && state != PlayingState.DIALOGUE) return;
        if (isMultiplayer && e.getKeyCode() == KeyEvent.VK_BACK_QUOTE) {
            overlayManager.getChatOverlay().toggle();
            return;
        }
        if (isMultiplayer && overlayManager.getChatOverlay().isActive()) {
            if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                overlayManager.getChatOverlay().toggle();
            }
            else overlayManager.getChatOverlay().keyReleased(e);
            return;
        }
        if (state != null) overlayManager.keyReleased(e);
        stateController.keyReleased(e, state);
    }

    @Override
    public void windowFocusLost(WindowEvent e) {
        getPlayer().resetDirections();
        stateController.resetKeys();
    }

    // Event
    public void onGamePaused(GamePausedEvent event) {
        eventHandlers.forEach(EventHandler::pause);
    }

    public void onGameResumed(GameResumedEvent event) {
        eventHandlers.forEach(EventHandler::unpause);
    }

    /**
     * Thread-safely locks keyboard input briefly and clears held keys after room transitions or resting.
     */
    public void flushAWTEventQueue() {
        this.inputLockTicks = 8;
        if (stateController != null) stateController.resetKeys();
    }

    /**
     * Returns true when active cutscenes, Player Ultimate, or scripted clash minigames should hide the HUD and boss bar.
     */
    public boolean isCinematicHudHidden() {
        boolean cutscene = context.getCutsceneManager() != null && context.getCutsceneManager().isActive();
        boolean ultimate = getPlayer() != null && getPlayer().getUltimateHandler() != null && getPlayer().getUltimateHandler().isActive();
        boolean clashSequence = context.getCombatSequenceManager() != null && context.getCombatSequenceManager().shouldHideHud();
        return cutscene || ultimate || clashSequence;
    }

    public Player getPlayer() {
        return world.getPlayer();
    }

    public ObjectManager getObjectManager() {
        return world.getObjectManager();
    }

    public LevelManager getLevelManager() {
        return world.getLevelManager();
    }

    public PlayingState getActiveState() {
        if (state == PlayingState.DYING) return null;
        return state;
    }

    public void setOverlay(PlayingState newOverlay) {
        this.state = newOverlay;
    }
}