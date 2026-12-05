package platformer.platform.debug;

import java.awt.*;

/**
 * Debug rendering contract for entities, objects, and spells.
 *
 * @param <G> The graphics context type.
 */
public interface Debug<G> {

    void hitBoxRenderer(G g, int xLevelOffset, int yLevelOffset, Color color);

    default void attackBoxRenderer(G g, int xLevelOffset, int yLevelOffset) {}
}