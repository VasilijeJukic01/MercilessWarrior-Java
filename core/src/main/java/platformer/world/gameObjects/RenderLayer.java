package platformer.world.gameObjects;

/**
 * Defines which world rendering pass draws a {@link GameObject}.
 */
public enum RenderLayer {
    BELOW_TERRAIN,
    FLUID_OVERLAY,
    FOREGROUND_ENTITIES
}