package platformer.world.levels.metadata;

import lombok.Getter;
import lombok.Setter;

/**
 * Defines a static or dynamically flickering point light placed in a room JSON.
 */
@Getter
@Setter
public class LightMetadata {

    private double x, y;
    private int radius;
    private String color;
    private String flicker;
    private Double intensity;

    public double getIntensityValue() {
        return intensity != null ? Math.max(0.0, Math.min(2.0, intensity)) : 1.0;
    }
}