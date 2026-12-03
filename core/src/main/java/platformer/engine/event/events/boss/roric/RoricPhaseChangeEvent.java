package platformer.engine.event.events.boss.roric;

import platformer.engine.event.Event;
import platformer.gameplay.entities.enemies.boss.roric.RoricPhaseManager;

/**
 * Published when the Roric boss fight transitions to a new phase.
 *
 * @param newPhase The new phase of the Roric boss fight.
 */
public record RoricPhaseChangeEvent(RoricPhaseManager.RoricPhase newPhase) implements Event {}