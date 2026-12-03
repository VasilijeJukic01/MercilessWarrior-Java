package platformer.engine.controller;

import platformer.engine.core.Framework;
import platformer.engine.core.Game;
import platformer.engine.core.GameContext;
import platformer.platform.debug.DebugSettings;
import platformer.platform.debug.DebugTeleporterDialog;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.ui.OverlayChangeEvent;
import platformer.gameplay.entities.follower.Follower;
import platformer.gameplay.entities.player.Player;
import platformer.gameplay.entities.player.PlayerAction;
import platformer.world.gameObjects.GameObject;
import platformer.world.gameObjects.objects.Herb;
import platformer.world.levels.LvlTriggerType;
import platformer.engine.state.types.PlayingState;
import platformer.ui.transition.TransitionDirection;

import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.*;

/**
 * Handles keyboard and mouse input during active gameplay.
 */
public class GameStateController {

    private final ActionManager<Integer> pressActions = new ActionManager<>();
    private final ActionManager<Integer> releaseActions = new ActionManager<>();

    private final Set<Integer> pressedKeys = new TreeSet<>();

    private final GameContext context;
    private final Game game;
    private final Player player;

    public GameStateController(GameContext context) {
        this.context = context;
        this.player = context.getGameState().getPlayer();
        this.game = context.getGameState().getGame();
        initPressActions();
        initReleaseActions();
    }

    private void initAction(ActionManager<Integer> actionManager, String command, Runnable action) {
        KeyboardController kc = Framework.getInstance().getKeyboardController();
        actionManager.addAction(kc.getKeyForCommand(command), action);
    }

    private void initPressActions() {
        KeyboardController kc = Framework.getInstance().getKeyboardController();

        initAction(pressActions, "Move Left", () -> player.addAction(PlayerAction.LEFT));
        initAction(pressActions, "Move Right", () -> player.addAction(PlayerAction.RIGHT));
        initAction(pressActions, "Jump", () -> {
            player.addAction(PlayerAction.JUMP);
            player.queueJumpBuffer();
        });
        initAction(pressActions, "Dash", () -> {
            if (context.getCombatSequenceManager() != null && context.getCombatSequenceManager().isDashDisabled()) return;
            boolean canDash = player.checkAction(PlayerAction.CAN_DASH);
            if (canDash) player.getActionHandler().doDash();
        });
        initAction(pressActions, "Attack", () -> {
            if (context.getCombatSequenceManager() != null && context.getCombatSequenceManager().handleAttackInput()) {
                return;
            }
            if (player.getUltimateHandler().isActive()) {
                player.getUltimateHandler().handleRhythmInput();
            }
            else if (context.getGameState().getActiveState() != PlayingState.DIALOGUE) {
                player.performAttack();
            }
        });
        initAction(pressActions, "Ultimate", () -> {
            if (context.getGameState().getActiveState() == null) {
                player.getUltimateHandler().tryActivate();
            }
        });
        initAction(pressActions, "Flames", () -> {
            if (pressedKeys.contains(kc.getKeyForCommand("Flames")) && player.getSpellState() != 0) return;
            player.getActionHandler().doSpell();
        });
        initAction(pressActions, "Shield", () -> {
            if (context.getCombatSequenceManager() != null && context.getCombatSequenceManager().handleShieldInput()) {
                return;
            }
            boolean block = player.checkAction(PlayerAction.BLOCK);
            if (block) return;
            player.setBlock(true);
        });
        initAction(pressActions, "QuickUse1", () -> player.getInventory().useQuickSlotItem(0, player));
        initAction(pressActions, "QuickUse2", () -> player.getInventory().useQuickSlotItem(1, player));
        initAction(pressActions, "QuickUse3", () -> player.getInventory().useQuickSlotItem(2, player));
        initAction(pressActions, "QuickUse4", () -> player.getInventory().useQuickSlotItem(3, player));
        initAction(pressActions, "Look Down", () -> player.addAction(PlayerAction.LOOK_DOWN));
    }

    private void initReleaseActions() {
        initAction(releaseActions, "Pause", () -> {
            PlayingState overlay = context.getGameState().getActiveState();
            PlayingState newOverlay = (overlay != null) ? null : PlayingState.PAUSE;
            EventBus.getInstance().publish(new OverlayChangeEvent(newOverlay));
        });
        initAction(releaseActions, "Move Left", () -> {
            player.removeAction(PlayerAction.LEFT);
            player.removeAction(PlayerAction.ON_WALL);
        });
        initAction(releaseActions, "Move Right", () -> {
            player.removeAction(PlayerAction.RIGHT);
            player.removeAction(PlayerAction.ON_WALL);
        });
        initAction(releaseActions, "Jump", () -> player.removeAction(PlayerAction.JUMP));
        initAction(releaseActions, "Dash", () -> player.addAction(PlayerAction.CAN_DASH));
        initAction(releaseActions, "Transform", () -> player.setCanTransform(true));
        initAction(releaseActions, "Flames", () -> {
            if (player.getSpellState() == 1) player.setSpellState(2);
        });
        initAction(releaseActions, "Attack", () -> {
            if (context.getGameState().getActiveState() == PlayingState.DIALOGUE)
                context.getDialogueManager().updateDialogue("STANDARD");
        });
        initAction(releaseActions, "Fireball", () -> player.getActionHandler().doFireBall());
        initAction(releaseActions, "Interact", this::interact);
        initAction(releaseActions, "Inventory", this::openInventory);
        initAction(releaseActions, "Perks", this::openPerks);
        initAction(releaseActions, "Quest", this::openQuests);
        initAction(releaseActions, "Accept", () -> context.getDialogueManager().acceptQuestion());
        initAction(releaseActions, "Decline", () -> context.getDialogueManager().declineQuestion());
        initAction(releaseActions, "Minimap", () -> {
            EventBus.getInstance().publish(new OverlayChangeEvent(PlayingState.MINIMAP));
            context.getGameState().getOverlayManager().refreshCurrentOverlay();
        });
        initAction(releaseActions, "Look Down", () -> player.removeAction(PlayerAction.LOOK_DOWN));
    }

    // Mouse
    public void mouseClicked(MouseEvent e) {
        context.getGameState().getOverlayManager().mouseClicked(e);
    }

    public void mousePressed(MouseEvent e) {
        context.getGameState().getOverlayManager().mousePressed(e);
    }

    public void mouseReleased(MouseEvent e) {
        context.getGameState().getOverlayManager().mouseReleased(e);
    }

    public void mouseMoved(MouseEvent e) {
        context.getGameState().getOverlayManager().mouseMoved(e);
    }

    public void mouseDragged(MouseEvent e) {
        context.getGameState().getOverlayManager().mouseDragged(e);
    }

    // Keyboard
    public void keyPressed(KeyEvent e, PlayingState state) {
        if (isBreakableState(state) && e.getKeyCode() != KeyEvent.VK_ESCAPE) return;
        if (state == PlayingState.GAME_OVER && e.getKeyCode() != KeyEvent.VK_ESCAPE) return;

        if (state == PlayingState.GAME_OVER && e.getKeyCode() == KeyEvent.VK_ESCAPE) {
            context.getGameState().reset();
            game.startMenuState();
            return;
        }

        int key = e.getKeyCode();
        if (pressedKeys.contains(key)) return;
        pressedKeys.add(key);

        pressActions.execute(key);
    }

    public void keyReleased(KeyEvent e, PlayingState state) {
        if (state == PlayingState.GAME_OVER) return;

        int key = e.getKeyCode();

        releaseActions.execute(key);

        switch (key) {
            case KeyEvent.VK_F1 -> showHitBox();
            case KeyEvent.VK_F2 -> activateStaminaCheat();
            case KeyEvent.VK_F3 -> activateHealthCheat();
            case KeyEvent.VK_F4 -> activateCoinsCheat();
            case KeyEvent.VK_F5 -> openDebugTeleporter();
            default -> {}
        }
        pressedKeys.remove(key);
        context.getGameState().getOverlayManager().keyPressed(e);
    }

    // Actions
    private void interact() {
        if (context.getGameState().getActiveState() == PlayingState.DIALOGUE) return;
        Optional<String> object = Optional.ofNullable(context.getObjectManager().getIntersectingObject());
        object.ifPresent(this::handleInteraction);
    }

    private void handleInteraction(String id) {
        if (id.startsWith("Door:")) {
            String destination = id.substring("Door:".length());
            if (destination.equals("exit")) {
                context.getInteriorManager().returnToMainMap();
            }
            else if (destination.startsWith("room:")) {
                enterRoomThroughDoor(destination.substring("room:".length()));
            }
            else context.getInteriorManager().loadInterior(destination);
        }
        else if (Objects.equals(id, "Loot") || Objects.equals(id, "Container")) {
            EventBus.getInstance().publish(new OverlayChangeEvent(PlayingState.LOOTING));
        }
        else if (Objects.equals(id, "Table")) {
            EventBus.getInstance().publish(new OverlayChangeEvent(PlayingState.CRAFTING));
        }
        else if (Objects.equals(id, "Herb")) {
            if (context.getObjectManager().getIntersection() instanceof Herb herb) {
                context.getObjectManager().harvestHerb(herb);
            }
        }
        else if (Objects.equals(id, "Revive")) {
            Follower follower = context.getObjectManager().getActiveFollower();
            if (follower != null) {
                follower.revive();
                context.getObjectManager().setIntersection(null);
            }
        }
        else activateDialogue(id);
    }

    private void enterRoomThroughDoor(String target) {
        String[] parts = target.split(":");
        String levelId = parts[0].trim();
        LvlTriggerType spawnType = LvlTriggerType.SPAWN_A;
        if (parts.length > 1) {
            try {
                spawnType = LvlTriggerType.valueOf(parts[1].trim().toUpperCase());
            } catch (IllegalArgumentException ignored) {}
        }

        LvlTriggerType finalSpawn = spawnType;
        context.getGameState().getTransitionManager().startTransition(
                TransitionDirection.FROM_BOTTOM,
                () -> context.getWorldTransitionCoordinator().enterRoom(levelId, finalSpawn, null, null)
        );
    }

    private void activateDialogue(String id) {
        if (context.getObjectManager().getIntersection() instanceof GameObject object) {
            context.getDialogueManager().activateDialogue(id, object);
        }
    }

    private void openInventory() {
        EventBus.getInstance().publish(new OverlayChangeEvent(PlayingState.INVENTORY));
    }

    private void openPerks() {
        PlayingState active = context.getGameState().getActiveState();
        EventBus.getInstance().publish(new OverlayChangeEvent(active == PlayingState.PERKS ? null : PlayingState.PERKS));
    }

    private void openQuests() {
        EventBus.getInstance().publish(new OverlayChangeEvent(PlayingState.QUEST));
    }

    private void showHitBox() {
        if (!Framework.getInstance().getAccount().isEnableCheats()) return;
        DebugSettings.getInstance().setDebugMode(!DebugSettings.getInstance().isDebugMode());
        Logger.getInstance().notify("HitBox functionality changed.", Message.WARNING);
    }

    private void activateHealthCheat() {
        if (!Framework.getInstance().getAccount().isEnableCheats()) return;
        player.changeHealth(100);
        Logger.getInstance().notify("Health cheat activated.", Message.WARNING);
    }

    private void activateStaminaCheat() {
        if (!Framework.getInstance().getAccount().isEnableCheats()) return;
        player.changeStamina(100);
        player.getUltimateHandler().addCharge(100);
        Logger.getInstance().notify("Stamina & Ultimate cheat activated.", Message.WARNING);
    }

    private void activateCoinsCheat() {
        if (!Framework.getInstance().getAccount().isEnableCheats()) return;
        player.changeCoins(99999);
        player.changeUpgradeTokens(50);
        Logger.getInstance().notify("Coins cheat activated.", Message.WARNING);
    }

    private void openDebugTeleporter() {
        if (!Framework.getInstance().getAccount().isEnableCheats()) return;
        DebugTeleporterDialog.toggle(context);
    }

    private boolean isBreakableState(PlayingState state) {
        PlayingState[] breakableStates = {
                PlayingState.SHOP,
                PlayingState.BLACKSMITH,
                PlayingState.PERKS,
                PlayingState.DIALOGUE,
                PlayingState.SAVE,
                PlayingState.INVENTORY,
                PlayingState.QUEST,
                PlayingState.CRAFTING,
                PlayingState.LOOTING,
                PlayingState.MINIMAP,
        };

        return Arrays.stream(breakableStates).anyMatch(breakableState -> breakableState == state);
    }

    public void resetKeys() {
        pressedKeys.clear();
    }
}