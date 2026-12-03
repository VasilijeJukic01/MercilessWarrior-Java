package platformer.world.levels;

import lombok.Getter;
import lombok.Setter;
import platformer.world.levels.metadata.RoomData;

/**
 * Runtime instance of a decoration placed in a {@link Level}, carrying its immutable placement data with per-instance interactive state (cut stubble and foliage bend).
 */
@Getter
public class PlacedDecoration {

    private final RoomData.DecorationPlacement data;
    private final String resolvedTileset;

    @Setter private boolean cut = false;
    @Setter private double bend = 0.0;

    public PlacedDecoration(RoomData.DecorationPlacement data, String defaultTileset) {
        this.data = data;
        this.resolvedTileset = (data.getTileset() != null && !data.getTileset().isBlank()) ? data.getTileset() : defaultTileset;
    }

    public String getId() {
        return data.getId();
    }

    public int getX() {
        return data.getX();
    }

    public int getY() {
        return data.getY();
    }

    public int getLayer() {
        return data.getLayer();
    }

    public double getRotation() {
        return data.getRotationValue();
    }

    public double getScaleX() {
        return data.getScaleXValue();
    }

    public double getScaleY() {
        return data.getScaleYValue();
    }

    public int getOffsetX() {
        return data.getOffsetXValue();
    }

    public int getOffsetY() {
        return data.getOffsetYValue();
    }

    public boolean hasCustomTransform() {
        return data.hasCustomTransform();
    }

    public void resetState() {
        this.cut = false;
        this.bend = 0.0;
    }
}