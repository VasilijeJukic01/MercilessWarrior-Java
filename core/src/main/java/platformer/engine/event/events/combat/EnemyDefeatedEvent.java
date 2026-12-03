package platformer.engine.event.events.combat;

import platformer.engine.event.Event;
import platformer.gameplay.entities.enemies.Enemy;

/**
 * An event that is published when an enemy has been defeated.
 *
 * @param defeatedEnemy The enemy instance that was defeated.
 */
public record EnemyDefeatedEvent(Enemy defeatedEnemy) implements Event {}