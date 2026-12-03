package platformer.ui.overlays;

import platformer.engine.core.GameContext;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.ui.GamePausedEvent;
import platformer.engine.event.events.ui.GameResumedEvent;
import platformer.engine.event.events.ui.OverlayChangeEvent;
import platformer.engine.state.types.GameState;
import platformer.engine.state.types.PlayingState;
import platformer.ui.overlays.screens.*;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.HashMap;
import java.util.Map;

/**
 * Manages the overlays that are displayed on top of the game screen.
 * <p>
 * Overlays are used to display additional information or options to the player.
 * The overlay that is displayed is determined by the current playing state.
 */
public class OverlayManager {

    private final GameState gameState;
    private final Map<PlayingState, Overlay<MouseEvent, KeyEvent, Graphics>> overlays;

    private ChatOverlay chatOverlay;

    public OverlayManager(GameState gameState) {
        this.gameState = gameState;
        this.overlays = new HashMap<>();
    }

    public void wire(GameContext context) {
        this.overlays.put(PlayingState.PAUSE, new PauseOverlay(gameState));
        this.overlays.put(PlayingState.GAME_OVER, new GameOverOverlay(gameState.getGame()));
        this.overlays.put(PlayingState.SHOP, new ShopOverlay(gameState));
        this.overlays.put(PlayingState.BLACKSMITH, new BlacksmithOverlay(context));
        this.overlays.put(PlayingState.DIALOGUE, new DialogueOverlay());
        this.overlays.put(PlayingState.SAVE, new SaveGameOverlay(context));
        this.overlays.put(PlayingState.INVENTORY, new InventoryOverlay(gameState));
        this.overlays.put(PlayingState.PERKS, new PerksOverlay(context));
        this.overlays.put(PlayingState.CRAFTING, new CraftingOverlay(gameState));
        this.overlays.put(PlayingState.LOOTING, new LootingOverlay(context));
        this.overlays.put(PlayingState.QUEST, new QuestOverlay(context));
        this.overlays.put(PlayingState.MINIMAP, new MinimapOverlay(context));
        this.chatOverlay = new ChatOverlay(gameState);
    }

    // Core
    public void update(PlayingState playingState) {
        if (gameState.isMultiplayer()) chatOverlay.update();
        if (playingState == null) return;
        Overlay<MouseEvent, KeyEvent, Graphics> overlay = overlays.get(playingState);
        if (overlay != null) {
            overlay.update();
        }
    }

    public void render(Graphics g) {
        PlayingState overlay = gameState.getActiveState();
        if (overlay != null) {
            overlays.get(overlay).render(g);
        }
        if (gameState.isMultiplayer() && !gameState.getContext().getCutsceneManager().isActive()) {
            chatOverlay.render(g);
        }
    }

    public void mouseClicked(MouseEvent e) {
        PlayingState overlay = gameState.getActiveState();
        if (overlay != null) {
            overlays.get(overlay).mouseClicked(e);
        }
    }

    public void mousePressed(MouseEvent e) {
        if (gameState.isMultiplayer()) chatOverlay.mousePressed(e);
        PlayingState overlay = gameState.getActiveState();
        if (overlay != null) {
            overlays.get(overlay).mousePressed(e);
        }
    }

    public void mouseReleased(MouseEvent e) {
        if (gameState.isMultiplayer()) chatOverlay.mouseReleased(e);
        PlayingState overlay = gameState.getActiveState();
        if (overlay != null) {
            overlays.get(overlay).mouseReleased(e);
        }
    }

    public void mouseMoved(MouseEvent e) {
        PlayingState overlay = gameState.getActiveState();
        if (overlay != null) {
            overlays.get(overlay).mouseMoved(e);
        }
    }

    public void mouseDragged(MouseEvent e) {
        if (gameState.isMultiplayer()) chatOverlay.mouseDragged(e);
        PlayingState overlay = gameState.getActiveState();
        if (overlay != null) {
            overlays.get(overlay).mouseDragged(e);
        }
    }

    public void keyPressed(KeyEvent e) {
        PlayingState overlay = gameState.getActiveState();
        if (overlay != null) overlays.get(overlay).keyPressed(e);
    }

    public void keyReleased(KeyEvent e) {
        PlayingState overlay = gameState.getActiveState();
        if (overlay != null) overlays.get(overlay).keyReleased(e);
    }

    public void reset() {
        chatOverlay.reset();
        overlays.get(PlayingState.SHOP).reset();
        overlays.get(PlayingState.CRAFTING).reset();
        overlays.get(PlayingState.DIALOGUE).reset();
        overlays.get(PlayingState.SAVE).reset();
    }

    public void refreshCurrentOverlay() {
        PlayingState currentState = gameState.getActiveState();
        if (currentState != null) overlays.get(currentState).reset();
    }

    public void onOverlayChange(OverlayChangeEvent event) {
        PlayingState oldOverlay = gameState.getActiveState();
        PlayingState newOverlay = event.newOverlay();
        if (oldOverlay == PlayingState.PAUSE && newOverlay != PlayingState.PAUSE) {
            EventBus.getInstance().publish(new GameResumedEvent());
        }
        gameState.setOverlay(newOverlay);
        if (newOverlay == PlayingState.PAUSE && oldOverlay != PlayingState.PAUSE) {
            EventBus.getInstance().publish(new GamePausedEvent());
        }
    }

    public Map<PlayingState, Overlay<MouseEvent, KeyEvent, Graphics>> getOverlays() {
        return overlays;
    }

    public ChatOverlay getChatOverlay() {
        return chatOverlay;
    }
}
