package platformer.world.levels.interior;

import platformer.engine.animation.AssetManager;
import platformer.engine.core.GameContext;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.world.objects.ObjType;
import platformer.world.levels.Level;
import platformer.world.levels.LvlTriggerType;
import platformer.world.levels.metadata.RoomData;
import platformer.ui.transition.TransitionDirection;

import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.util.*;

/**
 * Auto-discovers interior rooms from {@code /levels/*.json} where {@code interior == true} or {@code tileset == "Invisible"} and lazily loads them into cache.
 */
public class InteriorManager {

    private static final int MAX_CACHED_INTERIORS = 3;

    private GameContext context;

    private final Map<String, RoomData> interiorsData = new HashMap<>();
    private final Map<String, Level> interiorsCache = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Level> eldest) {
            return size() > MAX_CACHED_INTERIORS && !eldest.getKey().equals(currentInteriorId);
        }
    };

    private boolean isInterior = false;
    private String currentInteriorId = "";
    private Point previousLocation;

    public InteriorManager() {
        discoverInteriors();
    }

    public void wire(GameContext context) {
        this.context = context;
    }

    private void discoverInteriors() {
        for (String levelPath : AssetManager.getInstance().getAssetPaths("/levels/", ".json")) {
            String id = levelPath.substring("/levels/".length(), levelPath.length() - ".json".length());
            RoomData data = RoomData.loadFromPath(levelPath);
            if (data != null && data.isInteriorRoom()) {
                interiorsData.put(id, data);
            }
        }
    }

    private Level getOrLoadInterior(String id) {
        Level cached = interiorsCache.get(id);
        if (cached != null) return cached;

        RoomData data = interiorsData.get(id);
        if (data == null) return null;

        Level level = new Level(data);
        interiorsCache.put(id, level);
        return level;
    }

    public void loadInterior(String destination) {
        String id = destination;
        LvlTriggerType targetSpawn = LvlTriggerType.SPAWN_A;
        if (destination.contains(":")) {
            String[] parts = destination.split(":");
            id = parts[0];
            try {
                targetSpawn = LvlTriggerType.valueOf(parts[1]);
            } catch (IllegalArgumentException ignored) {}
        }

        if (interiorsData.containsKey(id)) {
            final String targetId = id;
            final LvlTriggerType spawnType = targetSpawn;

            Runnable loadCallback = () -> {
                if (!this.isInterior) {
                    Rectangle2D.Double playerBox = context.getGameState().getPlayer().getHitBox();
                    this.previousLocation = new Point((int) playerBox.x, (int) playerBox.y);
                }

                this.isInterior = true;
                this.currentInteriorId = targetId;
                Level interiorLevel = getOrLoadInterior(targetId);
                if (interiorLevel == null) {
                    Logger.getInstance().notify("Failed to load interior JSON: " + targetId, Message.ERROR);
                    return;
                }
                RoomData data = interiorLevel.getRoomData();

                interiorLevel.gatherData();
                if (data.getClearEnemiesFlag() != null && context.getWorldMemoryManager().hasFlag(data.getClearEnemiesFlag())) {
                    interiorLevel.getEnemiesMap().clear();
                }
                if (data.getClearLootFlag() != null && context.getWorldMemoryManager().hasFlag(data.getClearLootFlag())) {
                    interiorLevel.getObjectsMap().remove(ObjType.LOOT);
                }

                boolean hideCombatHud = (data.getHideCombatHud() != null) ? data.getHideCombatHud() : "tavern".equalsIgnoreCase(targetId);
                context.getWorldTransitionCoordinator().enterInterior(interiorLevel, spawnType, hideCombatHud);
            };

            context.getGameState().getTransitionManager().startTransition(
                    TransitionDirection.FROM_BOTTOM,
                    loadCallback
            );
        } else {
            Logger.getInstance().notify("Interior not found: " + id, Message.ERROR);
        }
    }

    /**
     * Restores the physics map, respawns the overworld entities, and teleports the player back to the exact location they were standing before they entered the building.
     */
    public void returnToMainMap() {
        Runnable returnCallback = () -> {
            this.isInterior = false;
            this.currentInteriorId = "";
            context.getWorldTransitionCoordinator().exitInterior(previousLocation);
        };

        context.getGameState().getTransitionManager().startTransition(
                TransitionDirection.FROM_TOP,
                returnCallback
        );
    }

    /**
     * Resets interior tracking state and re-parses all cached interior levels so save-specific flags are evaluated cleanly when loading a save.
     */
    public void resetAllCachedInteriors() {
        this.isInterior = false;
        this.currentInteriorId = "";
        this.previousLocation = null;
        interiorsCache.clear();
    }

    public boolean isInterior() {
        return isInterior;
    }

    public String getCurrentInteriorId() {
        return currentInteriorId;
    }

    public Set<String> getInteriorIds() {
        return Collections.unmodifiableSet(interiorsData.keySet());
    }

    public void clearInteriorState() {
        this.isInterior = false;
        this.currentInteriorId = "";
    }
}