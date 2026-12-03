package platformer.engine.event.events.world;

import platformer.engine.event.Event;

/**
 * Published when a Jump Pad propels the player upward.
 *
 * @param worldX The horizontal center of the pad in world pixels.
 * @param worldY The top surface of the pad in world pixels.
 */
public record JumpPadLaunchedEvent(double worldX, double worldY) implements Event {}