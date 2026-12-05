package platformer.world.levels;

import platformer.engine.animation.AssetManager;
import platformer.shared.utils.ImageUtils;

import java.awt.image.BufferedImage;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import static platformer.shared.constants.Constants.GAME_HEIGHT;
import static platformer.shared.constants.Constants.GAME_WIDTH;

/**
 * Lazily loads room backgrounds by convention from {@code /images/levels/backgrounds/<id>.png}
 * into a bounded LRU cache to keep VRAM and heap usage constant across biomes and interiors.
 */
public class BackgroundManager {

    private static final int MAX_CACHED_BACKGROUNDS = 6;
    private static final String BACKGROUNDS_DIR = "/images/levels/backgrounds/";
    private static final String DEFAULT_BACKGROUND_ID = "FOREST_ROOTS";

    private static final Map<String, BufferedImage> CACHE = Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> eldest) {
                    return size() > MAX_CACHED_BACKGROUNDS;
                }
            }
    );

    private final Map<String, String> backgroundPaths = new HashMap<>();

    public BackgroundManager() {
        indexBackgroundAssets();
    }

    private void indexBackgroundAssets() {
        for (String path : AssetManager.getInstance().getAssetPaths(BACKGROUNDS_DIR, ".png")) {
            String relative = path.substring(BACKGROUNDS_DIR.length());
            if (relative.contains("/")) continue;
            String stem = relative.substring(0, relative.length() - ".png".length()).toUpperCase(Locale.ROOT);
            backgroundPaths.put(stem, path);
        }
    }

    /**
     * Retrieves a viewport-scaled background image by its asset ID.
     */
    public BufferedImage getBackground(String id) {
        return getBackground(id, true);
    }

    /**
     * Retrieves a background image by ID using case-insensitive convention lookup,
     * caching the scaled or native-resolution result in the bounded LRU cache.
     */
    public BufferedImage getBackground(String id, boolean scaleToViewport) {
        if (id == null || id.isBlank()) return getDefaultBackground();

        String normalizedId = id.trim().toUpperCase(Locale.ROOT);
        String cacheKey = normalizedId + ":" + scaleToViewport;
        BufferedImage cached = CACHE.get(cacheKey);
        if (cached != null) return cached;
        String assetPath = backgroundPaths.get(normalizedId);
        if (assetPath == null) {
            return DEFAULT_BACKGROUND_ID.equals(normalizedId) ? null : getDefaultBackground();
        }
        BufferedImage img = scaleToViewport ? ImageUtils.importImage(assetPath, GAME_WIDTH, GAME_HEIGHT) : ImageUtils.importImage(assetPath, -1, -1);
        if (img != null) {
            CACHE.put(cacheKey, img);
            return img;
        }
        return DEFAULT_BACKGROUND_ID.equals(normalizedId) ? null : getDefaultBackground();
    }

    /**
     * Returns the fallback background image when a room omits or references a missing background ID.
     */
    public BufferedImage getDefaultBackground() {
        return getBackground(DEFAULT_BACKGROUND_ID, true);
    }
}