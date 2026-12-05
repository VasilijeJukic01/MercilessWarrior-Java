package platformer.engine.event.events.world;

import platformer.engine.event.Event;
import platformer.world.objects.GameObject;

/**
 * Unified event published when any persistent GameObject changes to a permanent world state.
 */
public record ObjectStatePersistedEvent(GameObject object) implements Event {}