package platformer.gameplay.combat;

import platformer.engine.core.GameContext;
import platformer.engine.event.events.combat.ClashRequestedEvent;
import platformer.engine.event.events.boss.roric.RoricBarrageRequestedEvent;
import platformer.gameplay.combat.types.RoricArrowBarrage;
import platformer.gameplay.combat.types.RoricGaleTether;
import platformer.gameplay.combat.types.RoricTempestNova;
import platformer.gameplay.entities.player.Player;
import platformer.world.levels.LevelManager;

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
    private final RoricTempestNova roricTempestNova = new RoricTempestNova();

    public CombatSequenceManager() {
        register(clashManager);
        register(roricArrowBarrage);
        register(roricGaleTether);
        register(roricTempestNova);
    }

    public void wire(GameContext context) {
        clashManager.wire(context);
        roricArrowBarrage.wire(context);
        roricGaleTether.wire(context);
        roricTempestNova.wire(context);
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
        switch (event.mode()) {
            case GALE_TETHER -> roricGaleTether.tryStart(event.roric());
            case FINALE_BLITZ -> roricTempestNova.tryStart(event.roric());
            default -> roricArrowBarrage.tryStart(event.roric());
        }
    }

    public boolean hasActiveSequence() {
        for (CombatSequence seq : sequences) {
            if (seq.isActive()) return true;
        }
        return false;
    }

    public boolean isDashDisabled() {
        for (CombatSequence seq : sequences) {
            if (seq.isActive() && seq.disablesPlayerDash()) return true;
        }
        return false;
    }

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

    public boolean shouldHideHud() {
        for (CombatSequence seq : sequences) {
            if (seq.isActive() && seq.hidesHud()) return true;
        }
        return false;
    }

    public boolean shouldFreezeWorldVisuals() {
        for (CombatSequence seq : sequences) {
            if (seq.isActive() && seq.freezesWorldVisuals()) return true;
        }
        return false;
    }
}