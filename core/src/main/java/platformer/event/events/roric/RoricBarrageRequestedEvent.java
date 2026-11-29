package platformer.event.events.roric;

import platformer.event.Event;
import platformer.model.entities.enemies.boss.Roric;

/**
 * Published when Roric's minigame is triggered:
 * - galeTetherMode = false (default when parrying Roric's melee strike): starts Minigame 1 (Emerald Arrow Barrage).
 * - galeTetherMode = true (auto-triggered in Phases 1 & 2): starts Minigame 2 (Tempest Gale Tether).
 */
public record RoricBarrageRequestedEvent(Roric roric, boolean galeTetherMode) implements Event {
    public RoricBarrageRequestedEvent(Roric roric) {
        this(roric, false);
    }
}