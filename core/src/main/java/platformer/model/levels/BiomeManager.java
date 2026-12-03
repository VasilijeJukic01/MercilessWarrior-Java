package platformer.model.levels;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import lombok.Getter;
import platformer.animation.AssetManager;
import platformer.audio.types.Ambience;
import platformer.audio.types.Song;
import platformer.debug.logger.Logger;
import platformer.debug.logger.Message;
import platformer.model.effects.weather.WeatherType;
import platformer.model.levels.info.RoomData;

import java.awt.*;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static platformer.constants.FilePaths.BIOMES_PATH;

/**
 * Loads biome definitions from /meta/biomes.json and resolves tilesets, music, ambience, tint,
 * and weather profiles with optional per-room overrides from {@link RoomData}.
 */
public class BiomeManager {

    private static volatile BiomeManager instance;

    @Getter
    public static class BiomeDefinition {
        private String tileset = "Forest";
        private String song = "FOREST_1";
        private String ambience = "FOREST";
        private String ambientTint = "#018278";
        private int ambientTintAlpha = 60;
        private boolean stormMode = false;
        private boolean dynamicWeather = true;
        private String forcedWeather;
        private Map<String, Double> weatherWeights;

        private transient Color cachedTint;

        public Color getTintColor() {
            if (ambientTintAlpha <= 0 || ambientTint == null || ambientTint.isBlank()) return null;
            if (cachedTint == null) {
                try {
                    Color base = Color.decode(ambientTint.trim());
                    cachedTint = new Color(base.getRed(), base.getGreen(), base.getBlue(), Math.min(255, ambientTintAlpha));
                } catch (NumberFormatException ignored) {
                    cachedTint = new Color(1, 130, 120, 60);
                }
            }
            return cachedTint;
        }
    }

    private final Map<String, BiomeDefinition> biomes = new HashMap<>();
    private final BiomeDefinition defaultBiome = new BiomeDefinition();

    private BiomeManager() {
        loadBiomes();
    }

    public static BiomeManager getInstance() {
        if (instance == null) {
            synchronized (BiomeManager.class) {
                if (instance == null) instance = new BiomeManager();
            }
        }
        return instance;
    }

    private void loadBiomes() {
        try (InputStream is = AssetManager.getInstance().getResourceAsStream(BIOMES_PATH)) {
            if (is == null) return;
            try (InputStreamReader reader = new InputStreamReader(is, StandardCharsets.UTF_8)) {
                Type type = new TypeToken<Map<String, BiomeDefinition>>() {}.getType();
                Map<String, BiomeDefinition> loaded = new Gson().fromJson(reader, type);
                if (loaded != null) {
                    loaded.forEach((k, v) -> biomes.put(k.toUpperCase(), v));
                }
            }
        } catch (Exception e) {
            Logger.getInstance().notify("Failed to load biomes.json: " + e.getMessage(), Message.ERROR);
        }
    }

    public BiomeDefinition getBiome(String biomeId) {
        if (biomeId == null || biomeId.isBlank()) return biomes.getOrDefault("FOREST", defaultBiome);
        return biomes.getOrDefault(biomeId.toUpperCase(), biomes.getOrDefault("FOREST", defaultBiome));
    }

    /**
     * Resolves the terrain tileset name for a room, preserving Invisible and custom room overrides
     * while letting the biome's configured tileset override the default Forest tileset.
     */
    public String resolveTileset(RoomData data) {
        String roomTileset = (data != null) ? data.getTileset() : null;
        if ("Invisible".equalsIgnoreCase(roomTileset)) return "Invisible";

        if (roomTileset != null && !roomTileset.isBlank() && !"Forest".equalsIgnoreCase(roomTileset)) {
            return roomTileset;
        }
        String biomeTileset = getBiome(data != null ? data.getBiome() : null).getTileset();
        if (biomeTileset != null && !biomeTileset.isBlank()) {
            return biomeTileset;
        }
        return (data != null) ? data.getEffectiveTileset() : "Forest";
    }

    public Song resolveSong(RoomData data) {
        String songName = (data != null && data.getMusic() != null && !data.getMusic().isBlank()) ? data.getMusic() : getBiome(data != null ? data.getBiome() : null).getSong();
        if (songName == null || songName.equalsIgnoreCase("NONE")) return null;
        try {
            return Song.valueOf(songName.toUpperCase());
        } catch (IllegalArgumentException e) {
            return Song.FOREST_1;
        }
    }

    public Ambience resolveAmbience(RoomData data, boolean isInterior) {
        if (isInterior) return null;
        String ambName = (data != null && data.getAmbience() != null && !data.getAmbience().isBlank()) ? data.getAmbience() : getBiome(data != null ? data.getBiome() : null).getAmbience();
        if (ambName == null || ambName.equalsIgnoreCase("NONE")) return null;
        try {
            return Ambience.valueOf(ambName.toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public Color resolveAmbientTint(RoomData data) {
        return getBiome(data != null ? data.getBiome() : null).getTintColor();
    }

    public boolean isStormMode(RoomData data) {
        if (data != null && data.getStormMode() != null) return data.getStormMode();
        return getBiome(data != null ? data.getBiome() : null).isStormMode();
    }

    /**
     * Returns whether dynamic outdoor weather should run in the given room.
     */
    public boolean isDynamicWeatherEnabled(RoomData data) {
        if (data != null && data.getWeatherEnabled() != null) return data.getWeatherEnabled();
        if (data != null && data.isInteriorRoom()) return false;
        return getBiome(data != null ? data.getBiome() : null).isDynamicWeather();
    }

    /**
     * Resolves any room-level or biome-level forced {@link WeatherType} override, or {@code null} for dynamic weather.
     */
    public WeatherType resolveForcedWeather(RoomData data) {
        if (data != null && data.getForcedWeather() != null && !data.getForcedWeather().isBlank()) {
            return parseWeatherType(data.getForcedWeather());
        }
        if (isStormMode(data)) {
            return WeatherType.STORM;
        }
        String biomeForced = getBiome(data != null ? data.getBiome() : null).getForcedWeather();
        if (biomeForced != null && !biomeForced.isBlank()) {
            return parseWeatherType(biomeForced);
        }
        return null;
    }

    /**
     * Returns configured per-biome weather selection weights, or an empty map to use defaults.
     */
    public Map<String, Double> resolveWeatherWeights(RoomData data) {
        Map<String, Double> weights = getBiome(data != null ? data.getBiome() : null).getWeatherWeights();
        return weights != null ? weights : Collections.emptyMap();
    }

    private WeatherType parseWeatherType(String name) {
        try {
            return WeatherType.valueOf(name.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}