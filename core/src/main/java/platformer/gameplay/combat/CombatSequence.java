package platformer.gameplay.combat;

import java.awt.*;

/**
 * Unified contract for interactive combat minigames and scripted boss duel sequences.
 */
public interface CombatSequence {

    boolean isActive();

    default boolean allowsPlayerFreeMovement() {
        return false;
    }

    default boolean disablesPlayerDash() {
        return false;
    }

    default boolean hidesHud() {
        return false;
    }

    default boolean freezesWorldVisuals() {
        return false;
    }

    default boolean onAttackInput() {
        return false;
    }

    default boolean onShieldInput() {
        return false;
    }

    void update();

    void render(Graphics g, int xLevelOffset, int yLevelOffset);

    void reset();
}