package platformer.event.events;

import platformer.event.Event;
import platformer.model.effects.weather.WeatherType;

/**
 * Published when the active outdoor weather state transitions to a new {@link WeatherType}.
 *
 * @param previous The previous weather state.
 * @param current  The new active weather state.
 */
public record WeatherChangedEvent(WeatherType previous, WeatherType current) implements Event {}