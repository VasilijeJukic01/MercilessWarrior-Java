package platformer.engine.event.events.progression;

import platformer.engine.event.Event;
import platformer.gameplay.perks.Perk;

/**
 * An event published when a player successfully unlocks or upgrades a perk.
 *
 * @param unlockedPerk The perk instance that was unlocked.
 */
public record PerkUnlockedEvent(Perk unlockedPerk) implements Event {}