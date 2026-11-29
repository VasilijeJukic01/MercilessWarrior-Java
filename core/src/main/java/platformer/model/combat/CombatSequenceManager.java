package platformer.model.combat;

import platformer.core.GameContext;
import platformer.event.events.ClashRequestedEvent;
import platformer.event.events.roric.RoricBarrageRequestedEvent;
import platformer.model.combat.types.RoricArrowBarrage;
import platformer.model.combat.types.RoricGaleTether;
import platformer.model.entities.player.Player;
import platformer.model.levels.LevelManager;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Coordinates all interactive {@link CombatSequence} minigames and boss duel sequences.
 */
public class CombatSequenceManager {

    private final List<CombatSequence> sequences = new ArrayList<>();
    private final ClashManager clashManager = new ClashManager();
    private final RoricArrowBarrage roricArrowBarrage = new RoricArrowBarrage();
    private final RoricGaleTether roricGaleTether = new RoricGaleTether();

    public CombatSequenceManager() {
        register(clashManager);
        register(roricArrowBarrage);
        register(roricGaleTether);
    }

    public void wire(GameContext context) {
        clashManager.wire(context);
        roricArrowBarrage.wire(context);
        roricGaleTether.wire(context);
    }

    public void register(CombatSequence sequence) {
        if (sequence != null) {
            sequences.add(sequence);
        }
    }

    public void onClashRequested(ClashRequestedEvent event) {
        clashManager.onClashRequested(event);
    }

    public void onRoricBarrageRequested(RoricBarrageRequestedEvent event) {
        if (event == null || event.roric() == null) return;
        if (event.galeTetherMode()) {
            roricGaleTether.tryStart(event.roric());
        }
        else {
            roricArrowBarrage.tryStart(event.roric());
        }
    }

    public boolean hasActiveSequence() {
        for (CombatSequence seq : sequences) {
            if (seq.isActive()) return true;
        }
        return false;
    }

    /**
     * Updates all registered sequences and returns true if an active sequence is controlling the world tick.
     */
    public boolean updateAndCheckWorldFreeze(Player player, LevelManager levelManager) {
        for (CombatSequence seq : sequences) {
            seq.update();
            if (seq.isActive()) {
                if (seq.allowsPlayerFreeMovement()) {
                    player.update();
                    levelManager.updateGrassInteraction(player);
                }
                return true;
            }
        }
        return false;
    }

    public boolean handleAttackInput() {
        for (CombatSequence seq : sequences) {
            if (seq.isActive() && seq.onAttackInput()) return true;
        }
        return false;
    }

    public boolean handleShieldInput() {
        for (CombatSequence seq : sequences) {
            if (seq.isActive() && seq.onShieldInput()) return true;
        }
        return false;
    }

    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        for (CombatSequence seq : sequences) {
            if (seq.isActive()) {
                seq.render(g, xLevelOffset, yLevelOffset);
            }
        }
    }

    public void reset() {
        for (CombatSequence seq : sequences) {
            seq.reset();
        }
    }
}