package platformer.engine.event.events.combat;

import platformer.engine.event.Event;
import platformer.gameplay.combat.ClashConfig;
import platformer.gameplay.entities.enemies.Enemy;

/**
 * Generic event published when a parry or combat trigger initiates an interactive aerial clash duel.
 */
public record ClashRequestedEvent(Enemy opponent, ClashConfig config) implements Event {}