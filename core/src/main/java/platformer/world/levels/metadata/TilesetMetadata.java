package platformer.world.levels.metadata;

import lombok.Getter;

@Getter
public class TilesetMetadata {

    private String name;
    private String spritePath;
    private int rows, columns;
    private int tileSizeInSprite;
    private int tileCount;

    private Boolean interiorFillEnabled;
    private String interiorFillPath;
    private String interiorBaseColor;
    private String interiorAccentColor;

}