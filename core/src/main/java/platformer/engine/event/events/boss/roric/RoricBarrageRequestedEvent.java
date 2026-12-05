package platformer.engine.event.events.boss.roric;

import platformer.engine.event.Event;
import platformer.gameplay.entities.enemies.boss.Roric;

/**
 * Published when one of Roric's interactive minigames is triggered.
 */
public record RoricBarrageRequestedEvent(Roric roric, Mode mode) implements Event {

    public enum Mode {
        ARROW_BARRAGE,
        GALE_TETHER,
        FINALE_BLITZ
    }

    public RoricBarrageRequestedEvent(Roric roric) {
        this(roric, Mode.ARROW_BARRAGE);
    }

    public RoricBarrageRequestedEvent(Roric roric, boolean galeTetherMode) {
        this(roric, galeTetherMode ? Mode.GALE_TETHER : Mode.ARROW_BARRAGE);
    }
}