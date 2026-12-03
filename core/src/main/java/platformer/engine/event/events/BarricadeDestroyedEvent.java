package platformer.engine.event.events;

import platformer.engine.event.Event;
import platformer.world.gameObjects.objects.Barricade;

/**
 * Published when a destructible or burnable barricade is cleared in the game world.
 *
 * @param barricade The Barricade instance that was destroyed.
 */
public record BarricadeDestroyedEvent(Barricade barricade) implements Event {}