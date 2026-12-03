package platformer.event.events;

import platformer.event.Event;

/**
 * Published when a Jump Pad propels the player upward.
 *
 * @param worldX The horizontal center of the pad in world pixels.
 * @param worldY The top surface of the pad in world pixels.
 */
public record JumpPadLaunchedEvent(double worldX, double worldY) implements Event {}