package platformer.engine.event.events;

import platformer.engine.event.Event;
import platformer.vfx.effects.weather.WeatherType;

/**
 * Published when the active outdoor weather state transitions to a new {@link WeatherType}.
 *
 * @param previous The previous weather state.
 * @param current  The new active weather state.
 */
public record WeatherChangedEvent(WeatherType previous, WeatherType current) implements Event {}