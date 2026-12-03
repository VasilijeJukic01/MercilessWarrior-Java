package platformer.engine.event.events.system;

import platformer.platform.debug.logger.Message;
import platformer.engine.event.Event;

/**
 * An event published when a message needs to be logged.
 *
 * @param message The log message content.
 * @param type    The severity or type of the log message.
 */
public record LogEvent(String message, Message type) implements Event {}