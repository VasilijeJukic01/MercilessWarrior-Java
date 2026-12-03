package platformer.engine.event.events.combat;

import platformer.engine.event.Event;
import platformer.gameplay.entities.enemies.Enemy;

/**
 * Published when a major boss has been defeated.
 *
 * @param boss The boss entity that was defeated.
 */
public record BossDefeatedEvent(Enemy boss) implements Event {}