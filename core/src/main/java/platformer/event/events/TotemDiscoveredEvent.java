package platformer.event.events;

import platformer.event.Event;
import platformer.model.gameObjects.objects.SaveTotem;

/**
 * Published when the player discovers a Save Totem for the first time.
 *
 * @param totem The SaveTotem instance that was discovered.
 */
public record TotemDiscoveredEvent(SaveTotem totem) implements Event { }