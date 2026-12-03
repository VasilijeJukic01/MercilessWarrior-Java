package platformer.world.levels.info;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.TypeAdapter;
import com.google.gson.annotations.JsonAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import platformer.engine.animation.AssetManager;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.world.levels.metadata.LightMetadata;
import platformer.world.levels.metadata.MinimapIconMetadata;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static platformer.shared.constants.FilePaths.LEVEL_DATA;

/**
 * Unified data model representing a complete game room loaded from {@code /levels/<id>.json}.
 * Replaces the legacy 3-panel PNG + split metadata JSON format.
 */
@Getter
@Setter
@NoArgsConstructor
public class RoomData {

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .create();

    private int formatVersion = 1;
    private int width;
    private int height;

    private String tileset = "Forest";
    private String biome = "FOREST";
    private String backgroundId = "FOREST1";
    private Boolean ambientParticlesEnabled = true;
    private Boolean interior;
    private Boolean hideCombatHud;
    private String clearEnemiesFlag;
    private String clearLootFlag;
    private String music;
    private String ambience;
    private Boolean stormMode;
    private Boolean weatherEnabled;
    private String forcedWeather;

    /**
     * Row-major [y][x] collidable terrain grid. {@code -1} = empty air, {@code >= 0} = tile sprite index.
     */
    @JsonAdapter(CompactIntMatrixAdapter.class)
    private int[][] tiles;

    /**
     * Optional sparse non-colliding foreground / subterranean terrain tiles.
     */
    private List<ForegroundTile> foregroundTiles;

    private List<DecorationPlacement> decorations = new ArrayList<>();
    private List<EnemyPlacement> enemies = new ArrayList<>();
    private List<ObjectPlacement> objects = new ArrayList<>();
    private List<NpcPlacement> npcs = new ArrayList<>();
    private List<TriggerPlacement> triggers = new ArrayList<>();
    private List<LightMetadata> lights;
    private List<EffectEmitterPlacement> effects;
    private List<MinimapIconMetadata> minimapIcons;

    public boolean isInteriorRoom() {
        return Boolean.TRUE.equals(interior) || "Invisible".equalsIgnoreCase(tileset);
    }

    public String getEffectiveTileset() {
        return (tileset != null && !tileset.isBlank()) ? tileset : "Forest";
    }

    public static Gson getGson() {
        return GSON;
    }

    public static RoomData load(String levelId) {
        String path = LEVEL_DATA.replace("$", levelId);
        return loadFromPath(path);
    }

    public static RoomData loadFromPath(String resourcePath) {
        try (InputStream is = AssetManager.getInstance().getResourceAsStream(resourcePath)) {
            if (is == null) return null;
            try (InputStreamReader reader = new InputStreamReader(is, StandardCharsets.UTF_8)) {
                return GSON.fromJson(reader, RoomData.class);
            }
        } catch (Exception e) {
            Logger.getInstance().notify("Failed to load room JSON (" + resourcePath + "): " + e.getMessage(), Message.ERROR);
            return null;
        }
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class ForegroundTile {
        private int x;
        private int y;
        private int id;

        public ForegroundTile(int x, int y, int id) {
            this.x = x;
            this.y = y;
            this.id = id;
        }
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class DecorationPlacement {
        private String id;
        private int x;
        private int y;
        private int layer;
        private String tileset;
        private Double rotation;
        private Double scaleX;
        private Double scaleY;
        private Integer offsetX;
        private Integer offsetY;

        public DecorationPlacement(String id, int x, int y, int layer) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.layer = layer;
        }

        public double getRotationValue() {
            return rotation != null ? rotation : 0.0;
        }

        public double getScaleXValue() {
            return (scaleX != null && scaleX != 0.0) ? scaleX : 1.0;
        }

        public double getScaleYValue() {
            return (scaleY != null && scaleY != 0.0) ? scaleY : 1.0;
        }

        public int getOffsetXValue() {
            return offsetX != null ? offsetX : 0;
        }

        public int getOffsetYValue() {
            return offsetY != null ? offsetY : 0;
        }

        public boolean hasCustomTransform() {
            return getRotationValue() != 0.0 || getScaleXValue() != 1.0 || getScaleYValue() != 1.0;
        }
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class EnemyPlacement {
        private String type;
        private int x;
        private int y;

        public EnemyPlacement(String type, int x, int y) {
            this.type = type;
            this.x = x;
            this.y = y;
        }
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class ObjectPlacement {
        private String type;
        private int x;
        private int y;
        private Integer offsetX;
        private Integer offsetY;
        private String destination;
        private String requiredFlag;
        private String excludeFlag;
        private String excludeQuestActive;
        private String dialogueId;
        private String promptLabel;
        private Boolean invisible;

        private String puzzleId;
        private Integer puzzleOrder;
        private Boolean requireNight;
        private String rewardFlag;

        public ObjectPlacement(String type, int x, int y) {
            this.type = type;
            this.x = x;
            this.y = y;
        }
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class NpcPlacement {
        private String type;
        private int x;
        private int y;
        private String direction;
        private String requiredFlag;
        private String excludeFlag;
        private String excludeQuestActive;
        private Boolean snapToGround;

        public NpcPlacement(String type, int x, int y) {
            this.type = type;
            this.x = x;
            this.y = y;
        }
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class TriggerPlacement {
        private String type;
        private int x;
        private int y;

        public TriggerPlacement(String type, int x, int y) {
            this.type = type;
            this.x = x;
            this.y = y;
        }
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class EffectEmitterPlacement {
        private double x;
        private double y;
        private Double width;
        private Double height;
        private String type;
        private String color;
        private String secondaryColor;
        private Double rate;
        private Double minSize;
        private Double maxSize;
        private Double angle;

        public double getWidthValue() {
            return (width != null && width > 0.0) ? width : 1.0;
        }

        public double getHeightValue() {
            return (height != null && height > 0.0) ? height : 1.0;
        }

        public double getAngleValue() {
            return angle != null ? angle : 18.0;
        }
    }

    /**
     * Serializes a 2D {@code int[][]} grid with one compact row per line for readable, diff-friendly JSON files.
     */
    public static class CompactIntMatrixAdapter extends TypeAdapter<int[][]> {
        @Override
        public void write(JsonWriter out, int[][] matrix) throws IOException {
            if (matrix == null) {
                out.nullValue();
                return;
            }
            out.beginArray();
            for (int[] row : matrix) {
                if (row == null) {
                    out.nullValue();
                    continue;
                }
                StringBuilder sb = new StringBuilder(row.length * 3 + 2);
                sb.append('[');
                for (int i = 0; i < row.length; i++) {
                    if (i > 0) sb.append(',');
                    sb.append(row[i]);
                }
                sb.append(']');
                out.jsonValue(sb.toString());
            }
            out.endArray();
        }

        @Override
        public int[][] read(JsonReader in) throws IOException {
            if (in.peek() == JsonToken.NULL) {
                in.nextNull();
                return null;
            }
            List<int[]> rows = new ArrayList<>();
            in.beginArray();
            while (in.hasNext()) {
                if (in.peek() == JsonToken.NULL) {
                    in.nextNull();
                    rows.add(new int[0]);
                    continue;
                }
                List<Integer> cols = new ArrayList<>();
                in.beginArray();
                while (in.hasNext()) {
                    cols.add(in.nextInt());
                }
                in.endArray();
                int[] rowArr = new int[cols.size()];
                for (int i = 0; i < cols.size(); i++) {
                    rowArr[i] = cols.get(i);
                }
                rows.add(rowArr);
            }
            in.endArray();
            return rows.toArray(new int[0][]);
        }
    }
}