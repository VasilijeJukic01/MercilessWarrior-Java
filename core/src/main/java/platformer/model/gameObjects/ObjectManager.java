package platformer.model.gameObjects;

import platformer.animation.SpriteManager;
import platformer.audio.Audio;
import platformer.audio.types.Sound;
import platformer.core.Framework;
import platformer.core.GameContext;
import platformer.core.config.BalanceManager;
import platformer.debug.logger.Logger;
import platformer.debug.logger.Message;
import platformer.model.entities.Direction;
import platformer.model.entities.enemies.Enemy;
import platformer.model.entities.follower.Follower;
import platformer.model.entities.player.Player;
import platformer.model.gameObjects.npc.Npc;
import platformer.model.gameObjects.npc.NpcType;
import platformer.model.gameObjects.objects.*;
import platformer.model.gameObjects.objects.Container;
import platformer.model.gameObjects.objects.traps.*;
import platformer.model.inventory.item.ShopItem;
import platformer.model.levels.Level;
import platformer.model.levels.Trigger;
import platformer.model.levels.metadata.GameObjectMetadata;
import platformer.model.levels.metadata.LevelMetadata;
import platformer.model.levels.metadata.NpcMetadata;
import platformer.model.projectiles.ProjectileFactory;
import platformer.model.quests.QuestManager;
import platformer.model.spells.SpellManager;
import platformer.model.world.WorldMemoryManager;
import platformer.physics.CollisionDetector;
import platformer.state.types.PlayingState;
import platformer.storage.StorageStrategy;

import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static platformer.constants.Constants.*;
import static platformer.physics.CollisionDetector.canLauncherSeeEntity;

/**
 * This class manages all the game objects in the game.
 * It handles the loading, updating, rendering and interactions between game objects and the player.
 */
@SuppressWarnings({"unchecked", "SameParameterValue"})
public class ObjectManager {

    private GameContext context;
    private CollisionHandler collisionHandler;
    private ObjectBreakHandler objectBreakHandler;
    private LootHandler lootHandler;

    private Interactable intersection = null;
    private Follower activeFollower;

    Class<? extends GameObject>[] updateClasses = new Class[]{
            Coin.class, Container.class, Potion.class, Spike.class,
            Shop.class, Blocker.class, SaveTotem.class, SmashTrap.class,
            Candle.class, Loot.class, Table.class, Board.class, Npc.class,
            Lava.class, Water.class, Brick.class, JumpPad.class,
            Herb.class, RoricTrap.class, Door.class, SawTrap.class,
            CrumblingPlatform.class, PendulumTrap.class, SporeTrap.class
    };
    Class<? extends GameObject>[] renderBelow = new Class[]{
            Container.class, Potion.class, Spike.class,
            Blocker.class, SmashTrap.class, Loot.class, Brick.class,
            SaveTotem.class, Shop.class, Table.class,
            Board.class, JumpPad.class, Herb.class, RoricTrap.class,
            Door.class, Candle.class, SawTrap.class,
            CrumblingPlatform.class, PendulumTrap.class, SporeTrap.class
    };
    Class<? extends GameObject>[] renderBehind = new Class[]{
            Lava.class, Water.class
    };

    private Map<ObjType, List<GameObject>> objectsMap = new HashMap<>();

    // Cache
    private final Map<Class<?>, List<? extends GameObject>> classCache = new ConcurrentHashMap<>();
    private final List<GameObject> cachedAllObjects = new ArrayList<>();

    // Debug
    private long lastRenderErrorLogMs = 0;

    public void wire(GameContext context) {
        this.context = context;
        this.collisionHandler = new CollisionHandler(context.getLevelManager(), this);
        this.lootHandler = new LootHandler(context);
        this.objectBreakHandler = new ObjectBreakHandler(this);
    }

    public void loadObjects(Level level) {
        if (!level.isInitialized()) level.gatherData();
        this.objectsMap = level.getObjectsMap();
        this.classCache.clear();
        rebuildAllObjectsCache();
        configureObjects();
        applyNpcMetadata();
        applyObjectMetadata();
        if (activeFollower != null) {
            activeFollower.setLevelTriggers(level.getTriggers());
        }
    }

    private void configureObjects() {
        if (lootHandler == null) return;
        int[][] lvlData = context.getLevelManager().getCurrentLevel().getLvlData();

        getObjects(Container.class).forEach(container -> {
            if (container.getItems().isEmpty()) lootHandler.generateCrateLoot(container);
        });
        StorageStrategy storageStrategy = Framework.getInstance().getStorageStrategy();
        getObjects(Shop.class).forEach(shop -> {
            List<ShopItem> inventory = storageStrategy.getShopInventory("DEFAULT_SHOP");
            if (inventory != null) {
                shop.getShopItems().clear();
                shop.getShopItems().addAll(inventory);
            }
        });
        for (Npc npc : getObjects(Npc.class)) {
            if (npc.getNpcType() == NpcType.BLACKSMITH || npc.getNpcType() == NpcType.SIR_DEJANOVIC) {
                double groundY = CollisionDetector.getGroundY(npc.getHitBox().getCenterX(), npc.getHitBox().y, lvlData);
                npc.getHitBox().y = groundY - npc.getHitBox().height + (int) (2 * SCALE);
            }
        }
        getObjects(Water.class).forEach(w -> w.setEffectManager(context.getEffectManager()));
        getObjects(Lava.class).forEach(l -> l.setEffectManager(context.getEffectManager()));
        getObjects(CrumblingPlatform.class).forEach(cp -> cp.setEffectManager(context.getEffectManager()));
        getObjects(SporeTrap.class).forEach(st -> st.setEffectManager(context.getEffectManager()));
        List<Trigger> triggers = context.getLevelManager().getCurrentLevel().getTriggers();
        getObjects(SawTrap.class).forEach(saw -> {
            saw.setEffectManager(context.getEffectManager());
            saw.setLevelTriggers(triggers);
        });
    }

    private void applyNpcMetadata() {
        NpcType activeFollowerType = context.getWorldMemoryManager() != null ? context.getWorldMemoryManager().getActiveFollower() : null;

        for (Npc npc : getObjects(Npc.class)) {
            if (npc.getNpcType() == NpcType.RORIC) continue;
            npc.setAlive(npc.getNpcType() != activeFollowerType);
        }

        LevelMetadata meta = context.getLevelManager().getCurrentLevelMetadata();
        if (meta == null || meta.getNpcs() == null) return;

        WorldMemoryManager memory = context.getWorldMemoryManager();
        QuestManager quests = context.getQuestManager();
        int[][] lvlData = context.getLevelManager().getCurrentLevel().getLvlData();
        for (NpcMetadata npcMeta : meta.getNpcs()) {
            Npc existing = getNpcByType(npcMeta.getType());
            if (!npcMeta.isConditionMet(memory, quests) || npcMeta.getType() == activeFollowerType) {
                if (existing != null) existing.setAlive(false);
                continue;
            }
            if (existing != null) existing.setAlive(true);
            else if (npcMeta.getX() != null && npcMeta.getY() != null) {
                spawnNpcFromMetadata(npcMeta, lvlData);
            }
        }
    }

    /**
     * Evaluates conditional visibility rules for game objects defined in the current level's metadata.
     */
    public void applyObjectMetadata() {
        LevelMetadata meta = context.getLevelManager().getCurrentLevelMetadata();
        if (meta == null || meta.getObjects() == null) return;

        WorldMemoryManager memory = context.getWorldMemoryManager();
        QuestManager quests = context.getQuestManager();
        for (GameObjectMetadata objMeta : meta.getObjects()) {
            List<GameObject> matchingObjects = objectsMap.get(objMeta.getType());
            if (matchingObjects == null) continue;

            boolean shouldBeActive = objMeta.isConditionMet(memory, quests);
            for (GameObject obj : matchingObjects) {
                int objTileX = (int) (obj.getHitBox().x / TILES_SIZE);
                int objTileY = (int) (obj.getHitBox().y / TILES_SIZE);
                if (objMeta.matchesObject(objTileX, objTileY)) {
                    obj.setAlive(shouldBeActive);
                    if (obj instanceof Door door && objMeta.getDestination() != null) {
                        door.setDestination(objMeta.getDestination());
                    }
                    if (obj instanceof Board board) {
                        if (objMeta.getDialogueId() != null) board.setDialogueKey(objMeta.getDialogueId());
                        if (objMeta.getPromptLabel() != null) board.setPromptLabel(objMeta.getPromptLabel());
                        if (objMeta.getInvisible() != null) board.setInvisible(objMeta.getInvisible());
                    }
                }
            }
        }
    }

    private void spawnNpcFromMetadata(NpcMetadata npcMeta, int[][] lvlData) {
        int px = npcMeta.getX() * TILES_SIZE;
        int py = npcMeta.getY() * TILES_SIZE;
        Npc npc = new Npc(ObjType.NPC, px, py, npcMeta.getType());
        double groundY = CollisionDetector.getGroundY(px, py, lvlData);
        npc.getHitBox().x = px;
        npc.getHitBox().y = groundY - npc.getHitBox().height;
        if (npcMeta.getDirection() != null) npc.setDirection(npcMeta.getDirection());
        addGameObject(npc);
    }

    // Intersection Handler
    /**
     * Handles the interactions between the player and interactable objects in the game.
     * It checks if the player is intersecting with any interactable object and updates the intersection accordingly.
     * <p>
     * It resolves overlapping hitboxes by prioritizing the object nearest to the player's center.
     * It manages the interaction lifecycle by triggering onEnter, onExit, and onIntersect events for the chosen target.
     *
     * @param player The player object that is interacting with the game world.
     */
    private void handleInteractions(Player player) {
        Interactable interactable = null;
        double minDistance = Double.MAX_VALUE;

        for (GameObject obj : getAllObjects()) {
            if (obj instanceof Interactable && obj.isAlive() && obj.intersects(player.getHitBox())) {
                double dist = player.getHitBox().getCenterX() - obj.getHitBox().getCenterX();
                double currentDistance = Math.abs(dist);
                if (currentDistance < minDistance) {
                    minDistance = currentDistance;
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

    /**
     * Checks if the player is colliding with any traps in the game.
     *
     * @param player The player object that is checking for collisions with traps.
     */
    private void checkPlayerTrapCollision(Player player) {
        for (Blocker b : getObjects(Blocker.class)) {
            if (b.isAlive() && b.isAnimate()) {
                if (b.getHitBox().intersects(player.getHitBox())) {
                    player.kill();
                }
            }
        }
        for (SmashTrap st : getObjects(SmashTrap.class)) {
            if (st.isAlive() && st.getAnimIndex() >= 1 && st.getAnimIndex() <= 6) {
                if (st.getHitBox().intersects(player.getHitBox())) {
                    player.triggerHazardRespawn(30);
                }
            }
        }
        for (RoricTrap trap : getObjects(RoricTrap.class)) {
            if (trap.isAlive() && !trap.isAnimate() && trap.getHitBox().intersects(player.getHitBox())) {
                player.changeHealth(-BalanceManager.getInstance().getCombat().getRoricTrapDamage(), trap);
            }
        }
    }

    private void checkEnemyTrapCollisions() {
        for (Spike spike : getObjects(Spike.class)) {
            context.getEnemyManager().checkEnemyTrapHit(spike);
        }
        for (SmashTrap smashTrap : getObjects(SmashTrap.class)) {
            context.getEnemyManager().checkEnemyTrapHit(smashTrap);
        }
        for (Lava lava : getObjects(Lava.class)) {
            context.getEnemyManager().checkEnemyTrapHit(lava);
        }
    }

    /**
     * Handles the collection of collectibles (coins and potions) by the player.
     *
     * @param player The player object that is collecting items.
     */
    private void handleCollectibles(Player player) {
        Stream.concat(getObjects(Coin.class).stream(), getObjects(Potion.class).stream())
                .filter(object -> object.isAlive() && player.getHitBox().intersects(object.getHitBox()))
                .forEach(object -> lootHandler.collectItem(object, player));
    }

    /**
     * Handles the interaction of a player with a herb item.
     *
     * @param herb The Herb object to be harvested.
     */
    public void harvestHerb(Herb herb) {
        lootHandler.harvestHerb(herb, context.getGameState().getPlayer());
    }

    // Collision Handler
    public double checkSolidObjectCollision(Rectangle2D.Double hitbox, double dx) {
        return collisionHandler.checkSolidObjectCollision(hitbox, dx);
    }

    /**
     * Returns an active one-way CrumblingPlatform currently supporting the player's feet from above, or null.
     */
    public CrumblingPlatform getSupportingCrumblingPlatform(Player player) {
        if (player == null) return null;
        for (CrumblingPlatform cp : getObjects(CrumblingPlatform.class)) {
            if (cp.canSupportFeet(player.getHitBox(), player.getAirSpeed())) {
                return cp;
            }
        }
        return null;
    }

    /**
     * Checks if the player is touching a solid box/brick object (CrumblingPlatforms are handled as one-way floors).
     */
    public boolean isPlayerTouchingObject(Player player) {
        return (collisionHandler.isTouchingObject(Container.class, player) || collisionHandler.isTouchingObject(Brick.class, player));
    }

    /**
     * Checks if the follower is touching a standable object without triggering crumbling platform decay.
     */
    public boolean isFollowerTouchingObject(Follower follower) {
        return collisionHandler.isTouchingObject(Container.class, follower) || collisionHandler.isTouchingObject(Brick.class, follower) || collisionHandler.isTouchingObject(CrumblingPlatform.class, follower);
    }

    /**
     * Checks if the player is glitched inside an object.
     *
     * @param player The player whose position is to be checked.
     * @return true if the player is glitched inside an object, false otherwise.
     */
    public boolean isPlayerGlitchedInObject(Player player) {
        return collisionHandler.isGlitchedInObject(Container.class, player);
    }

    /**
     * Gets the X coordinate of the boundary of an object that the player is colliding with.
     *
     * @param hitBox The hitbox of the player.
     * @param dx The desired change in the player's X coordinate.
     * @return The X coordinate of the object's boundary.
     */
    public double getXObjectBound(Rectangle2D.Double hitBox, double dx) {
        return collisionHandler.getXObjectBound(hitBox, dx);
    }

    // Object Break Handler
    public void checkObjectBreak(Rectangle2D.Double attackBox) {
        SpellManager spellManager = context.getSpellManager();
        objectBreakHandler.checkObjectBreak(attackBox, spellManager.getFlames(), context.getPlayer().getFlipSign());
    }

    public void checkObjectBreakByEnemy(Rectangle2D.Double attackBox) {
        objectBreakHandler.checkObjectBreakByEnemy(attackBox);
    }

    public void checkObjectBreakByPush(Rectangle2D.Double hitBox) {
        List<Container> containers = getObjects(Container.class);
        for (Container container : containers) {
            if (container.isAlive() && !container.isAnimate() && hitBox.intersects(container.getHitBox()))
                objectBreakHandler.breakContainerOnPush(container);
        }
    }

    public void generateLoot(Enemy e) {
        Rectangle2D.Double location = e.getHitBox();
        lootHandler.generateEnemyLoot(location, e.getEnemyType());
    }

    /**
     * Checks if the provided area intersects with any environmental hazards.
     *
     * @param area The hitbox to check.
     * @return true if danger is detected.
     */
    public boolean isDangerous(Rectangle2D.Double area) {
        for (Spike s : getObjects(Spike.class)) {
            if (s.getHitBox().intersects(area)) return true;
        }
        for (Lava l : getObjects(Lava.class)) {
            if (l.intersects(area)) return true;
        }
        for (SmashTrap st : getObjects(SmashTrap.class)) {
            if (st.getHitBox().intersects(area)) return true;
        }
        for (PendulumTrap pt : getObjects(PendulumTrap.class)) {
            if (pt.getHitBox().intersects(area)) return true;
        }
        for (SporeTrap st : getObjects(SporeTrap.class)) {
            if (st.getHitBox().intersects(area)) return true;
        }
        for (SawTrap saw : getObjects(SawTrap.class)) {
            if (saw.getHitBox().intersects(area)) return true;
        }
        return false;
    }

    // Launchers
    private boolean isPlayerInRangeForTrap(ArrowLauncher arrowLauncher, Player player) {
        int distance = (int) Math.abs(player.getHitBox().x - arrowLauncher.getHitBox().x);
        return distance <= TILES_SIZE * 5;
    }

    private boolean isPlayerInFrontOfTrap(ArrowLauncher arrowLauncher, Player player) {
        if (arrowLauncher.getObjType() == ObjType.ARROW_TRAP_LEFT) {
            return arrowLauncher.getHitBox().x > player.getHitBox().x;
        }
        else if (arrowLauncher.getObjType() == ObjType.ARROW_TRAP_RIGHT) {
            return arrowLauncher.getHitBox().x < player.getHitBox().x;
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
        addGameObject(new RoricTrap(x, y - (int) (65 * SCALE), direction));
    }

    // Core
    private <T extends GameObject> void updateObjects(Class<T> objectClass, int[][] lvlData) {
        getObjects(objectClass).forEach(obj -> obj.update(lvlData));
    }

    private <T extends GameObject> void renderObjects(Graphics g, int xLevelOffset, int yLevelOffset, Class<T> objectType) {
        try {
            if (objectType.equals(Coin.class)) return;
            getObjects(objectType).stream()
                    .filter(GameObject::isAlive)
                    .forEach(obj -> {
                        BufferedImage[] animations = SpriteManager.getInstance().getObjectAnimations(obj.getObjType());
                        if (animations != null || obj.getObjType() == ObjType.DOOR || obj.getObjType() == ObjType.WATER || obj.getObjType() == ObjType.LAVA) {
                            obj.render(g, xLevelOffset, yLevelOffset, animations);
                        }
                    });
        } catch (Exception e) {
            long now = System.currentTimeMillis();
            if (now - lastRenderErrorLogMs >= 1000) {
                lastRenderErrorLogMs = now;
                Logger.getInstance().notify("Render error in " + getClass().getSimpleName() + ": " + e.getMessage(), Message.ERROR);
            }
        }
    }

    public void update(int[][] lvlData, Player player) {
        Arrays.stream(updateClasses).forEach(clazz -> updateObjects(clazz, lvlData));
        getObjects(Water.class).forEach(w -> w.updatePlayerPhysics(player));
        getObjects(Lava.class).forEach(l -> l.updatePlayerPhysics(player));
        getObjects(SporeTrap.class).forEach(st -> st.checkPlayerDropHit(player));
        updateArrowLaunchers(lvlData, player);
        handleInteractions(player);
        handleCollectibles(player);
        checkPlayerTrapCollision(player);
        checkEnemyTrapCollisions();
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
        Arrays.stream(renderBelow).forEach(renderClass -> renderObjects(g, xLevelOffset, yLevelOffset, renderClass));
        renderArrowLaunchers(g, xLevelOffset, yLevelOffset);
    }

    public void secondRender(Graphics g, int xLevelOffset, int yLevelOffset) {
        Arrays.stream(renderBehind).forEach(renderClass -> renderObjects(g, xLevelOffset, yLevelOffset, renderClass));
        for (Spike spike : getObjects(Spike.class)) {
            if (spike.isAlive()) spike.renderTipGlint(g, xLevelOffset, yLevelOffset);
        }
        renderCoins(g, xLevelOffset, yLevelOffset);
        renderNpcs(g, xLevelOffset, yLevelOffset);
        boolean hidePrompt = (context.getGameState() != null && context.getGameState().getActiveState() == PlayingState.DIALOGUE) || (context.getCutsceneManager() != null && context.getCutsceneManager().isActive());
        if (intersection != null && !hidePrompt) {
            intersection.renderInteractionUI(g, xLevelOffset, yLevelOffset);
        }
    }

    private void renderCoins(Graphics g, int xLevelOffset, int yLevelOffset) {
        for (Coin coin : getObjects(Coin.class)) {
            if (coin.isAlive()) {
                BufferedImage[][] coinAnimations = SpriteManager.getInstance().getCoinAnimations();
                BufferedImage[] anims = coinAnimations[coin.getCoinType().getAnimationRow()];
                coin.render(g, xLevelOffset, yLevelOffset, anims);
            }
        }
    }

    private void renderNpcs(Graphics g, int xLevelOffset, int yLevelOffset) {
        for (Npc npc : getObjects(Npc.class)) {
            if (npc.isAlive()) {
                BufferedImage[] anims = SpriteManager.getInstance().getNpcAnimations(npc.getNpcType());
                npc.render(g, xLevelOffset, yLevelOffset, anims);
            }
        }
        if (activeFollower != null) {
            activeFollower.render(g, xLevelOffset, yLevelOffset);
        }
    }

    private void updateArrowLaunchers(int[][] lvlData, Player player) {
        for (ArrowLauncher arrowLauncher : getObjects(ArrowLauncher.class)) {
            boolean ready = !arrowLauncher.animate;

            double playerTopTile = player.getHitBox().y / TILES_SIZE;
            double playerBottomTile = (player.getHitBox().y + player.getHitBox().height) / TILES_SIZE;
            int arrowLauncherTile = arrowLauncher.getYTile();

            if (arrowLauncherTile < playerTopTile || arrowLauncherTile > playerBottomTile) ready = false;
            if (!isPlayerInRangeForTrap(arrowLauncher, player) || !isPlayerInFrontOfTrap(arrowLauncher, player)) ready = false;
            if (!canLauncherSeeEntity(lvlData, player.getHitBox(), arrowLauncher.getHitBox(), arrowLauncherTile)) ready = false;

            if (ready) arrowLauncher.setAnimate(true);
            arrowLauncher.update();
            if (arrowLauncher.getAnimIndex() == 9 && arrowLauncher.getAnimTick() == 0) {
                Audio.getInstance().getAudioPlayer().playSound(Sound.ARROW);
                Direction direction = (arrowLauncher.getObjType() == ObjType.ARROW_TRAP_RIGHT) ? Direction.LEFT : Direction.RIGHT;
                ProjectileFactory.createArrow(new Point((int) arrowLauncher.getHitBox().x, (int) arrowLauncher.getHitBox().y), direction);
            }
        }
    }

    private void renderArrowLaunchers(Graphics g, int xLevelOffset, int yLevelOffset) {
        for (ArrowLauncher al : getObjects(ArrowLauncher.class)) {
            if (al.isAlive()) {
                BufferedImage[] anims = SpriteManager.getInstance().getObjectAnimations(al.getObjType());
                al.render(g, xLevelOffset, yLevelOffset, anims);
            }
        }
    }

    public void spawnFollower(NpcType type, int x, int y) {
        this.activeFollower = new Follower(x, y, type, context.getEffectManager(), this);
        if (context.getLevelManager() != null && context.getLevelManager().getCurrentLevel() != null) {
            this.activeFollower.setLevelTriggers(context.getLevelManager().getCurrentLevel().getTriggers());
        }
    }

    public void despawnFollower() {
        this.activeFollower = null;
    }

    public Npc getNpcByType(NpcType type) {
        List<Npc> npcs = getObjects(Npc.class);
        for (Npc npc : npcs) {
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

    // Hashmap operations
    private List<GameObject> getAllObjects() {
        return cachedAllObjects;
    }

    public <T extends GameObject> List<T> getObjects(Class<T> objectType) {
        return (List<T>) classCache.computeIfAbsent(objectType, k ->
                getAllObjects().stream()
                        .filter(objectType::isInstance)
                        .map(objectType::cast)
                        .collect(Collectors.toList())
        );
    }

    public void addGameObject(GameObject gameObject) {
        ObjType type = gameObject.getObjType();
        objectsMap.computeIfAbsent(type, k -> new ArrayList<>()).add(gameObject);
        cachedAllObjects.add(gameObject);
        classCache.clear();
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
}