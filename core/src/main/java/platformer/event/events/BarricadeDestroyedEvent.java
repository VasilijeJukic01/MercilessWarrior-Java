package platformer.event.events;

import platformer.event.Event;
import platformer.model.gameObjects.objects.Barricade;

/**
 * Published when a destructible or burnable barricade is cleared in the game world.
 *
 * @param barricade The Barricade instance that was destroyed.
 */
public record BarricadeDestroyedEvent(Barricade barricade) implements Event {}