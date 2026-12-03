package platformer.world.levels;

import platformer.engine.animation.AssetManager;
import platformer.shared.utils.ImageUtils;

import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

import static platformer.shared.constants.FilePaths.DECORATION_SPRITES;

/**
 * This class is responsible for managing the level objects in the game.
 * It holds references to all the level objects and provides methods for loading their images.
 */
public class LevelObjectManager {

    private final Map<String, BufferedImage> models = new HashMap<>();

    public LevelObjectManager() {

    }

    /**
     * Retrieves the image for a given decoration ID from a specific tileset folder.
     * If the image is not already in the cache, it attempts to load it, caches it, and returns it.
     *
     * @param id The ID of the decoration.
     * @param tilesetName The name of the tileset, which corresponds to the subfolder.
     * @param filename The specific filename to use, which may differ from the ID.
     * @param isFlipped If true, the loaded image will be flipped horizontally.
     * @return The BufferedImage for the decoration, or null if it cannot be loaded.
     */
    public BufferedImage getModel(String id, String tilesetName, String filename, boolean isFlipped, boolean useLivelyVariant) {
        String baseFile = (filename != null && !filename.isEmpty()) ? filename : id;
        String targetFile = baseFile;

        if (useLivelyVariant) {
            String livelyPath = DECORATION_SPRITES + tilesetName.toLowerCase() + "/" + baseFile + "_LIVELY.png";
            if (AssetManager.getInstance().hasAsset(livelyPath)) targetFile = baseFile + "_LIVELY";
        }

        String cacheKey = tilesetName + ":" + targetFile + (isFlipped ? ":flipped" : "");
        if (models.containsKey(cacheKey)) return models.get(cacheKey);
        String imagePath = DECORATION_SPRITES + tilesetName.toLowerCase() + "/" + targetFile + ".png";
        BufferedImage image = ImageUtils.importImage(imagePath, -1, -1);

        if (image != null) {
            if (isFlipped) image = ImageUtils.flipImage(image);
            models.put(cacheKey, image);
        }

        return image;
    }

}
