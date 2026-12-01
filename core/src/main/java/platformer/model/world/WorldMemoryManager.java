package platformer.model.world;

import platformer.core.Framework;
import platformer.core.GameContext;
import platformer.debug.logger.Logger;
import platformer.debug.logger.Message;
import platformer.event.EventBus;
import platformer.event.events.BarricadeDestroyedEvent;
import platformer.event.events.BrickDestroyedEvent;
import platformer.event.events.EnemyDefeatedEvent;
import platformer.event.events.PreSaveEvent;
import platformer.event.events.TotemDiscoveredEvent;
import platformer.model.entities.enemies.Enemy;
import platformer.model.entities.enemies.EnemyType;
import platformer.model.gameObjects.GameObject;
import platformer.model.gameObjects.ObjType;
import platformer.model.gameObjects.npc.NpcType;
import platformer.model.gameObjects.objects.Barricade;
import platformer.model.gameObjects.objects.Brick;
import platformer.model.levels.Level;
import platformer.model.levels.info.RoomData;

import java.util.*;

import static platformer.constants.Constants.TILES_SIZE;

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
        eventBus.register(BrickDestroyedEvent.class, e -> recordBrickBroken(e.brick()));
        eventBus.register(BarricadeDestroyedEvent.class, e -> recordBarricadeBroken(e.barricade()));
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
     * Strips permanently destroyed objects, barricades, defeated bosses, and cleared enemy groups from a Level.
     */
    public void applyPermMemory(String levelId, Level level) {
        List<GameObject> bricks = level.getObjectsMap().get(ObjType.BRICK);
        if (bricks != null) {
            bricks.removeIf(obj -> permanentFlags.contains(createBrickFlag(levelId, obj)));
        }

        for (ObjType bType : new ObjType[]{ObjType.WOOD_BARRICADE, ObjType.BRIAR_BARRICADE}) {
            List<GameObject> barricades = level.getObjectsMap().get(bType);
            if (barricades != null) {
                barricades.removeIf(obj -> obj instanceof Barricade b && permanentFlags.contains(createBarricadeFlag(levelId, b)));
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

    /**
     * Records a permanently broken shortcut brick.
     */
    public void recordBrickBroken(Brick brick) {
        String levelId = context.getLevelManager().getCurrentLevelId();
        permanentFlags.add(createBrickFlag(levelId, brick));
        syncToAccount();
    }

    public void recordBarricadeBroken(Barricade barricade) {
        String levelId = context.getLevelManager().getCurrentLevelId();
        permanentFlags.add(createBarricadeFlag(levelId, barricade));
        syncToAccount();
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

    // Actions
    private String createBrickFlag(String levelId, GameObject brick) {
        int tileX = (int) Math.round(brick.getHitBox().x / TILES_SIZE);
        int tileY = (int) Math.round(brick.getHitBox().y / TILES_SIZE);
        return "BRICK_" + levelId + "_" + tileX + "_" + tileY;
    }

    private String createBarricadeFlag(String levelId, Barricade barricade) {
        return "BARRICADE_" + levelId + "_" + barricade.getTileX() + "_" + barricade.getTileY();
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