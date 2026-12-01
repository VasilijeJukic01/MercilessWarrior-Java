package platformer.event.events;

import platformer.event.Event;
import platformer.model.gameObjects.GameObject;

/**
 * Unified event published when any persistent GameObject changes to a permanent world state.
 */
public record ObjectStatePersistedEvent(GameObject object) implements Event {}