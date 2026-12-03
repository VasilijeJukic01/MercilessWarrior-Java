package platformer.world.state;

import platformer.engine.core.Framework;
import platformer.engine.core.GameContext;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.combat.EnemyDefeatedEvent;
import platformer.engine.event.events.world.ObjectStatePersistedEvent;
import platformer.engine.event.events.system.PreSaveEvent;
import platformer.engine.event.events.world.TotemDiscoveredEvent;
import platformer.gameplay.entities.enemies.Enemy;
import platformer.gameplay.entities.enemies.EnemyType;
import platformer.world.objects.GameObject;
import platformer.world.objects.npc.NpcType;
import platformer.world.levels.Level;
import platformer.world.levels.metadata.RoomData;

import java.util.*;

/**
 * Centralizes all short-term and long-term world state persistence across named rooms.
 */
public class WorldMemoryManager {

    private static final int MAX_RECENT_ROOMS = 2;

    private GameContext context;

    // Short-term memory -> the last 2 visited room coordinates (A <-> B)
    private final Deque<String> recentRooms = new ArrayDeque<>();
    // Long-term memory -> permanent flags saved to Account
    private final Set<String> permanentFlags = new HashSet<>();

    public WorldMemoryManager() {}

    public void wire(GameContext context) {
        this.context = context;
        if (context.getGameState() != null) {
            registerEvents();
        }
    }

    private void registerEvents() {
        EventBus eventBus = EventBus.getInstance();
        eventBus.register(EnemyDefeatedEvent.class, this::onEnemyDefeated);
        eventBus.register(ObjectStatePersistedEvent.class, e -> recordObjectState(e.object()));
        eventBus.register(TotemDiscoveredEvent.class, e -> unlockCurrentRoomTotem());
        eventBus.register(PreSaveEvent.class, e -> syncToAccount());
    }

    /**
     * Manages the short-term room cache (A <-> B) and evicts/respawns the oldest room when entering a 3rd room.
     */
    public void onRoomEntered(String levelId, Level currentLevel) {
        if (!currentLevel.isInitialized()) currentLevel.gatherData();

        // Strip out permanently broken bricks / dead bosses
        applyPermMemory(levelId, currentLevel);

        // If moving back and forth between the 2 most recent rooms (A <-> B), don't reset anything!
        if (recentRooms.contains(levelId)) {
            recentRooms.remove(levelId);
            recentRooms.addLast(levelId);
            return;
        }

        // Entered a 3rd room (C) -> Evict the oldest room (A) so it respawns next time!
        if (recentRooms.size() >= MAX_RECENT_ROOMS) {
            String evictedLevelId = recentRooms.removeFirst();
            Level evictedLevel = context.getLevelManager().getLevel(evictedLevelId);
            if (evictedLevel != null) {
                evictedLevel.gatherData();
                applyPermMemory(evictedLevelId, evictedLevel);
                Logger.getInstance().notify("Room '" + evictedLevelId + "' evicted from short-term memory and respawned.", Message.INFORMATION);
            }
        }

        recentRooms.addLast(levelId);
    }

    /**
     * Strips permanently persisted objects, defeated persistent bosses, and cleared enemy groups from a Level.
     */
    public void applyPermMemory(String levelId, Level level) {
        for (List<GameObject> objList : level.getObjectsMap().values()) {
            if (objList != null) {
                objList.removeIf(obj -> {
                    String key = obj.getPersistenceKey(levelId);
                    return key != null && permanentFlags.contains(key);
                });
            }
        }

        for (List<Enemy> enemyList : level.getEnemiesMap().values()) {
            if (enemyList != null) {
                enemyList.removeIf(enemy -> enemy.isPersistentBoss() && permanentFlags.contains(createBossFlag(levelId, enemy.getEnemyType())));
            }
        }

        RoomData roomData = level.getRoomData();
        if (roomData != null && roomData.getClearEnemiesFlag() != null && hasFlag(roomData.getClearEnemiesFlag())) {
            level.getEnemiesMap().clear();
        }
    }

    public void setActiveFollower(NpcType type) {
        permanentFlags.removeIf(f -> f.startsWith("ACTIVE_FOLLOWER_"));
        if (type != null) {
            permanentFlags.add("ACTIVE_FOLLOWER_" + type.name());
        }
        syncToAccount();
    }

    public NpcType getActiveFollower() {
        for (String flag : permanentFlags) {
            if (flag.startsWith("ACTIVE_FOLLOWER_")) {
                try {
                    return NpcType.valueOf(flag.substring("ACTIVE_FOLLOWER_".length()));
                } catch (IllegalArgumentException ignored) {}
            }
        }
        return null;
    }

    private void recordObjectState(GameObject object) {
        if (object == null || context == null || context.getLevelManager() == null) return;
        String key = object.getPersistenceKey(context.getLevelManager().getCurrentLevelId());
        if (key != null && !key.isBlank()) {
            permanentFlags.add(key);
            syncToAccount();
        }
    }

    private void onEnemyDefeated(EnemyDefeatedEvent event) {
        Enemy defeated = event.defeatedEnemy();
        if (defeated.isPersistentBoss()) {
            String levelId = context.getLevelManager().getCurrentLevelId();
            permanentFlags.add(createBossFlag(levelId, defeated.getEnemyType()));
            syncToAccount();
        }
    }

    /**
     * Clears short-term memory so regular enemies respawn on death or rest.
     */
    public void reset() {
        for (String levelId : recentRooms) {
            Level level = context.getLevelManager().getLevel(levelId);
            if (level != null) {
                level.gatherData();
                applyPermMemory(levelId, level);
            }
        }
        recentRooms.clear();
    }

    // Account Syncing
    public void loadFromAccount(List<String> savedFlags) {
        permanentFlags.clear();
        recentRooms.clear();
        if (savedFlags != null) permanentFlags.addAll(savedFlags);
    }

    public void syncToAccount() {
        Framework.getInstance().getAccount().setWorldFlags(new ArrayList<>(permanentFlags));
    }

    private String createBossFlag(String levelId, EnemyType type) {
        return "BOSS_" + type.name() + "_" + levelId;
    }

    // Spawns
    public void unlockTotem(int totemId) {
        if (totemId >= 0) {
            addFlag("TOTEM_UNLOCKED_" + totemId);
        }
    }

    public boolean isTotemUnlocked(int totemId) {
        if (totemId < 0) return false;
        return hasFlag("TOTEM_UNLOCKED_" + totemId);
    }

    public void unlockCurrentRoomTotem() {
        if (context == null || context.getLevelManager() == null) return;
        int totemId = context.getLevelManager().getTotemIdForLevel(context.getLevelManager().getCurrentLevelId());
        if (totemId >= 0) {
            unlockTotem(totemId);
        }
    }

    // Flag Management
    public boolean hasFlag(String flag) {
        return permanentFlags.contains(flag);
    }

    public void addFlag(String flag) {
        if (flag != null && !flag.isEmpty()) {
            permanentFlags.add(flag);
            syncToAccount();
        }
    }

    public void removeFlag(String flag) {
        if (flag != null && permanentFlags.remove(flag)) {
            syncToAccount();
        }
    }

    public Set<String> getAllFlags() {
        return Collections.unmodifiableSet(permanentFlags);
    }
}