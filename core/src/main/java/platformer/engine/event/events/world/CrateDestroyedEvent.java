package platformer.engine.event.events.world;

import platformer.engine.event.Event;
import platformer.world.objects.environment.Container;

/**
 * An event published when a crate (or other container) is destroyed by the player.
 *
 * @param container The container instance that was destroyed.
 */
public record CrateDestroyedEvent(Container container) implements Event {}