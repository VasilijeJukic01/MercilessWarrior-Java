package platformer.world.objects;

import platformer.engine.animation.SpriteManager;
import platformer.engine.core.Framework;
import platformer.engine.core.GameContext;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.gameplay.entities.Direction;
import platformer.gameplay.entities.enemies.Enemy;
import platformer.gameplay.entities.follower.Follower;
import platformer.gameplay.entities.player.Player;
import platformer.world.objects.environment.JumpPad;
import platformer.world.objects.interactables.Herb;
import platformer.world.objects.interactables.Shop;
import platformer.world.objects.npc.Npc;
import platformer.world.objects.npc.NpcType;
import platformer.world.objects.pickups.Coin;
import platformer.world.objects.pickups.Potion;
import platformer.world.objects.traps.Blocker;
import platformer.world.objects.traps.CrumblingPlatform;
import platformer.world.objects.traps.RoricTrap;
import platformer.gameplay.inventory.item.ShopItem;
import platformer.world.levels.Level;
import platformer.world.quests.QuestManager;
import platformer.gameplay.spells.SpellManager;
import platformer.world.state.WorldMemoryManager;
import platformer.engine.state.types.PlayingState;
import platformer.platform.storage.StorageStrategy;

import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static platformer.shared.constants.Constants.SCALE;

/**
 * Manages all game objects in the active level polymorphically: loading, configuring, updating, rendering by layer, and interactions.
 */
@SuppressWarnings("unchecked")
public class ObjectManager {

    private GameContext context;
    private CollisionHandler collisionHandler;
    private ObjectBreakHandler objectBreakHandler;
    private LootHandler lootHandler;

    private Interactable intersection = null;
    private Follower activeFollower;

    private Map<ObjType, List<GameObject>> objectsMap = new HashMap<>();
    private final Map<Class<?>, List<? extends GameObject>> classCache = new ConcurrentHashMap<>();
    private final List<GameObject> cachedAllObjects = new ArrayList<>();
    private final List<GameObject> unmodifiableAllObjects = Collections.unmodifiableList(cachedAllObjects);

    private long lastRenderErrorLogMs = 0;

    public void wire(GameContext context) {
        this.context = context;
        this.collisionHandler = new CollisionHandler(context.getLevelManager(), this);
        this.lootHandler = new LootHandler(context);
        this.objectBreakHandler = new ObjectBreakHandler(context, this);
    }

    public void loadObjects(Level level) {
        if (!level.isInitialized()) level.gatherData();
        this.objectsMap = level.getObjectsMap();
        this.classCache.clear();
        rebuildAllObjectsCache();
        configureObjects();
        applyObjectMetadata();
    }

    private void configureObjects() {
        if (context == null) return;
        for (GameObject obj : cachedAllObjects) {
            obj.configure(context);
        }
    }

    /**
     * Evaluates inline conditional visibility rules on all NPCs and conditional GameObjects in the current room.
     */
    public void applyObjectMetadata() {
        WorldMemoryManager memory = context.getWorldMemoryManager();
        QuestManager quests = context.getQuestManager();
        NpcType activeFollowerType = (memory != null) ? memory.getActiveFollower() : null;

        for (Npc npc : getObjects(Npc.class)) {
            if (npc.getNpcType() == NpcType.RORIC && !npc.hasSpawnConditions()) continue;
            boolean visible = (npc.getNpcType() != activeFollowerType) && npc.isSpawnConditionMet(memory, quests, true);
            npc.setAlive(visible);
        }

        for (GameObject obj : cachedAllObjects) {
            if (obj instanceof Npc) continue;
            if (obj.hasSpawnConditions()) {
                obj.setAlive(obj.isSpawnConditionMet(memory, quests, false));
            }
        }
    }

    private void handleInteractions(Player player) {
        Interactable interactable = null;
        double minDistance = Double.MAX_VALUE;

        for (GameObject obj : cachedAllObjects) {
            if (obj instanceof Interactable && obj.isAlive() && obj.intersects(player.getHitBox())) {
                double dist = Math.abs(player.getHitBox().getCenterX() - obj.getHitBox().getCenterX());
                if (dist < minDistance) {
                    minDistance = dist;
                    interactable = (Interactable) obj;
                }
            }
        }

        if (activeFollower != null && activeFollower.isKnockedDown() && activeFollower.getHitBox().intersects(player.getHitBox())) {
            double followerDist = Math.abs(player.getHitBox().getCenterX() - activeFollower.getHitBox().getCenterX());
            if (followerDist < minDistance) interactable = activeFollower;
        }

        if (interactable != intersection) {
            if (intersection != null) intersection.onExit(player);
            if (interactable != null) interactable.onEnter(player);
            intersection = interactable;
        }
        if (intersection != null) intersection.onIntersect(player);
    }

    private void handleCollectibles(Player player) {
        Stream.concat(getObjects(Coin.class).stream(), getObjects(Potion.class).stream())
                .filter(object -> object.isAlive() && player.getHitBox().intersects(object.getHitBox()))
                .forEach(object -> lootHandler.collectItem(object, player));
    }

    public void harvestHerb(Herb herb) {
        lootHandler.harvestHerb(herb, context.getPlayer());
    }

    public double checkSolidObjectCollision(Rectangle2D.Double hitbox, double dx) {
        return collisionHandler.checkSolidObjectCollision(hitbox, dx);
    }

    public CrumblingPlatform getSupportingCrumblingPlatform(Player player) {
        if (player == null) return null;
        for (CrumblingPlatform cp : getObjects(CrumblingPlatform.class)) {
            if (cp.canSupportFeet(player.getHitBox(), player.getAirSpeed())) {
                return cp;
            }
        }
        return null;
    }

    public boolean isPlayerTouchingObject(Player player) {
        return collisionHandler.isTouchingStandableObject(player);
    }

    public boolean isFollowerTouchingObject(Follower follower) {
        return collisionHandler.isTouchingFollowerSurface(follower);
    }

    public boolean isPlayerGlitchedInObject(Player player) {
        return collisionHandler.isGlitchedInObject(player);
    }

    public double getXObjectBound(Rectangle2D.Double hitBox, double dx) {
        return collisionHandler.getXObjectBound(hitBox, dx);
    }

    public void checkObjectBreak(Rectangle2D.Double attackBox) {
        SpellManager spellManager = context.getSpellManager();
        objectBreakHandler.checkObjectBreak(attackBox, spellManager.getFlames(), context.getPlayer().getFlipSign());
    }

    public void checkObjectBreakByEnemy(Rectangle2D.Double attackBox) {
        objectBreakHandler.checkObjectBreakByEnemy(attackBox);
    }

    public void checkObjectBreakByPush(Rectangle2D.Double hitBox) {
        objectBreakHandler.checkObjectBreakByPush(hitBox);
    }

    public void generateLoot(Enemy e) {
        lootHandler.generateEnemyLoot(e.getHitBox(), e.getEnemyType());
    }

    /**
     * Checks whether the given area intersects any active environmental hazard.
     */
    public boolean isDangerous(Rectangle2D.Double area) {
        for (GameObject obj : cachedAllObjects) {
            if (obj.isAlive() && obj.isHazard() && obj.intersects(area)) {
                return true;
            }
        }
        return false;
    }

    public void activateBlockers(boolean value) {
        for (Blocker blocker : getObjects(Blocker.class)) {
            blocker.setAnimate(value);
            if (!value) blocker.stop();
        }
    }

    public void spawnRoricTrap(int x, int y, Direction direction) {
        RoricTrap trap = new RoricTrap(x, y - (int) (65 * SCALE), direction);
        trap.configure(context);
        addGameObject(trap);
    }

    // Core Update & Render
    public void update(int[][] lvlData, Player player) {
        List<GameObject> snapshot = new ArrayList<>(cachedAllObjects);
        for (GameObject obj : snapshot) {
            if (!obj.isAlive()) continue;
            obj.update(context, lvlData);
            obj.checkPlayerHazard(player);
            if (obj.canDamageEnemies()) {
                context.getEnemyManager().checkEnemyTrapHit(obj);
            }
        }

        handleInteractions(player);
        handleCollectibles(player);
        collisionHandler.updateObjectInAir();

        if (activeFollower != null) {
            List<Enemy> enemies = context.getEnemyManager().getAllEnemies();
            activeFollower.update(lvlData, player, enemies);
            for (JumpPad pad : getObjects(JumpPad.class)) {
                if (pad.isAlive() && pad.getHitBox().intersects(activeFollower.getHitBox()) && activeFollower.getAirSpeed() >= 0) {
                    activeFollower.launch(-6.0 * SCALE);
                }
            }
        }
    }

    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        renderLayer(g, xLevelOffset, yLevelOffset, RenderLayer.BELOW_TERRAIN);
    }

    public void secondRender(Graphics g, int xLevelOffset, int yLevelOffset) {
        renderLayer(g, xLevelOffset, yLevelOffset, RenderLayer.FLUID_OVERLAY);
        for (GameObject obj : cachedAllObjects) {
            if (obj.isAlive()) obj.renderPostOverlay(g, xLevelOffset, yLevelOffset);
        }
        renderLayer(g, xLevelOffset, yLevelOffset, RenderLayer.FOREGROUND_ENTITIES);

        if (activeFollower != null) {
            activeFollower.render(g, xLevelOffset, yLevelOffset);
        }

        boolean hidePrompt = (context.getGameState() != null && context.getGameState().getActiveState() == PlayingState.DIALOGUE) || (context.getCutsceneManager() != null && context.getCutsceneManager().isActive());
        if (intersection != null && !hidePrompt) {
            intersection.renderInteractionUI(g, xLevelOffset, yLevelOffset);
        }
    }

    private void renderLayer(Graphics g, int xLevelOffset, int yLevelOffset, RenderLayer layer) {
        try {
            for (GameObject obj : cachedAllObjects) {
                if (!obj.isAlive() || obj.getRenderLayer() != layer) continue;
                BufferedImage[] animations = SpriteManager.getInstance().getObjectAnimations(obj.getObjType());
                if (animations != null || !obj.requiresSpriteSheet()) {
                    obj.render(g, xLevelOffset, yLevelOffset, animations);
                }
            }
        } catch (Exception e) {
            long now = System.currentTimeMillis();
            if (now - lastRenderErrorLogMs >= 1000) {
                lastRenderErrorLogMs = now;
                Logger.getInstance().notify("Render error in " + getClass().getSimpleName() + ": " + e.getMessage(), Message.ERROR);
            }
        }
    }

    public void spawnFollower(NpcType type, int x, int y) {
        this.activeFollower = new Follower(x, y, type, context.getEffectManager(), this);
    }

    public void despawnFollower() {
        this.activeFollower = null;
    }

    public Npc getNpcByType(NpcType type) {
        for (Npc npc : getObjects(Npc.class)) {
            if (npc.getNpcType() == type) return npc;
        }
        return null;
    }

    // Reset
    public void reset() {
        this.intersection = null;
        this.classCache.clear();
        Level level = context.getLevelManager().getCurrentLevel();
        level.gatherData();
        if (!context.getLevelManager().isInArena() && !context.getInteriorManager().isInterior()) {
            context.getWorldMemoryManager().applyPermMemory(context.getLevelManager().getCurrentLevelId(), level);
        }
        loadObjects(level);
        resetFollowers();
    }

    public void refreshShopData() {
        StorageStrategy storageStrategy = Framework.getInstance().getStorageStrategy();
        getObjects(Shop.class).forEach(shop -> {
            List<ShopItem> inventory = storageStrategy.getShopInventory("DEFAULT_SHOP");
            if (inventory != null) {
                shop.getShopItems().clear();
                shop.getShopItems().addAll(inventory);
            }
        });
    }

    private void rebuildAllObjectsCache() {
        cachedAllObjects.clear();
        for (List<GameObject> list : objectsMap.values()) {
            if (list != null) cachedAllObjects.addAll(list);
        }
    }

    private void resetFollowers() {
        NpcType followerType = context.getQuestManager().getActiveFollowerType();
        if (followerType != null) {
            Player player = context.getPlayer();
            spawnFollower(followerType, (int) player.getHitBox().x, (int) player.getHitBox().y);
        }
        else despawnFollower();
    }

    public List<GameObject> getAllObjects() {
        return unmodifiableAllObjects;
    }

    public <T extends GameObject> List<T> getObjects(Class<T> objectType) {
        return (List<T>) classCache.computeIfAbsent(objectType, k ->
                cachedAllObjects.stream()
                        .filter(objectType::isInstance)
                        .map(objectType::cast)
                        .collect(Collectors.toList())
        );
    }

    public void addGameObject(GameObject gameObject) {
        ObjType type = gameObject.getObjType();
        objectsMap.computeIfAbsent(type, k -> new ArrayList<>()).add(gameObject);
        cachedAllObjects.add(gameObject);
        classCache.keySet().removeIf(k -> k.isInstance(gameObject));
    }

    public String getIntersectingObject() {
        if (intersection != null) {
            return intersection.getInteractionPrompt();
        }
        return null;
    }

    public Follower getActiveFollower() {
        return this.activeFollower;
    }

    public Interactable getIntersection() {
        return intersection;
    }

    public void setIntersection(Interactable intersection) {
        this.intersection = intersection;
    }

    public ObjectBreakHandler getObjectBreakHandler() {
        return objectBreakHandler;
    }

    public LootHandler getLootHandler() {
        return lootHandler;
    }
}