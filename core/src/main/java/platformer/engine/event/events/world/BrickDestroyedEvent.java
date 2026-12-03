package platformer.engine.event.events.world;

import platformer.engine.event.Event;
import platformer.world.objects.environment.Brick;

/**
 * An event published when a brick is destroyed in the game world.
 *
 * @param brick The Brick object that was destroyed.
 */
public record BrickDestroyedEvent(Brick brick) implements Event {}