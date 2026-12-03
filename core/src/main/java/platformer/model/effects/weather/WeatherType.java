package platformer.model.effects.weather;

import lombok.Getter;

/**
 * Defines dynamic outdoor weather states and their normalized atmospheric channel targets.
 */
@Getter
public enum WeatherType {
    SUNNY(0.0f, 0.12f, 0.0f, 0.0f, false),
    WINDY(0.0f, 0.85f, 0.08f, 0.28f, false),
    FOGGY(0.0f, 0.20f, 1.0f, 0.55f, false),
    LIGHT_RAIN(0.38f, 0.35f, 0.32f, 0.72f, false),
    HEAVY_RAIN(0.76f, 0.65f, 0.45f, 0.88f, false),
    STORM(1.0f, 1.0f, 0.52f, 1.0f, true);

    private final float rainIntensity;
    private final float windIntensity;
    private final float fogDensity;
    private final float cloudCover;
    private final boolean lightning;

    WeatherType(float rainIntensity, float windIntensity, float fogDensity, float cloudCover, boolean lightning) {
        this.rainIntensity = rainIntensity;
        this.windIntensity = windIntensity;
        this.fogDensity = fogDensity;
        this.cloudCover = cloudCover;
        this.lightning = lightning;
    }
}