package platformer.engine.event.events.combat;

import platformer.engine.event.Event;

/**
 * Published when the player makes a choice that initiates a major fight.
 *
 * @param bossId A unique identifier for the boss being fought (e.g., "RORIC").
 */
public record FightInitiatedEvent(String bossId) implements Event {}