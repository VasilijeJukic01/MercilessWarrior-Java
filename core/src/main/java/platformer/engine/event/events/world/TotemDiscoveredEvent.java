package platformer.engine.event.events.world;

import platformer.engine.event.Event;
import platformer.world.objects.interactables.SaveTotem;

/**
 * Published when the player discovers a Save Totem for the first time.
 *
 * @param totem The SaveTotem instance that was discovered.
 */
public record TotemDiscoveredEvent(SaveTotem totem) implements Event { }