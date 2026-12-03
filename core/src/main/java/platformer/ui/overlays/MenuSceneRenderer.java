package platformer.ui.overlays;

import platformer.engine.core.GameContext;
import platformer.vfx.effects.EffectManager;
import platformer.vfx.effects.RainManager;
import platformer.vfx.effects.TimeCycleManager;
import platformer.vfx.effects.lighting.LightManager;
import platformer.gameplay.entities.enemies.EnemyManager;
import platformer.gameplay.entities.player.Player;
import platformer.world.gameObjects.ObjectManager;
import platformer.world.levels.Level;
import platformer.world.levels.LevelManager;
import platformer.world.levels.LvlTriggerType;
import platformer.world.minimap.MinimapManager;
import platformer.gameplay.projectiles.ProjectileManager;
import platformer.world.quests.QuestManager;
import platformer.gameplay.spells.SpellManager;
import platformer.world.state.WorldMemoryManager;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.Random;

import static platformer.shared.constants.Constants.*;

/**
 * Renders the main menu background scene by running the 'menu' level through the core engine managers.
 */
public class MenuSceneRenderer {

    private static final String MENU_LEVEL_ID = "menu";

    private final LevelManager levelManager;
    private final ObjectManager objectManager;
    private final EnemyManager enemyManager;
    private final EffectManager effectManager;
    private final RainManager rainManager;
    private final LightManager lightManager;
    private final TimeCycleManager timeCycleManager;
    private final Player player;

    private final Random rand = new Random();
    private int lightningCooldown = 1600;
    private int doubleFlashTimer = -1;
    private float stormFlashAlpha = 0.0f;

    public MenuSceneRenderer() {
        GameContext menuContext = new GameContext();

        this.levelManager = new LevelManager();
        this.objectManager = new ObjectManager();
        this.enemyManager = new EnemyManager();
        this.effectManager = new EffectManager();
        this.rainManager = new RainManager();
        this.lightManager = new LightManager();
        this.timeCycleManager = new TimeCycleManager();

        ProjectileManager projectileManager = new ProjectileManager();
        SpellManager spellManager = new SpellManager();
        MinimapManager minimapManager = new MinimapManager();
        QuestManager questManager = new QuestManager();
        WorldMemoryManager worldMemoryManager = new WorldMemoryManager();

        menuContext.setLevelManager(levelManager);
        menuContext.setObjectManager(objectManager);
        menuContext.setEnemyManager(enemyManager);
        menuContext.setEffectManager(effectManager);
        menuContext.setRainManager(rainManager);
        menuContext.setLightManager(lightManager);
        menuContext.setTimeCycleManager(timeCycleManager);
        menuContext.setProjectileManager(projectileManager);
        menuContext.setSpellManager(spellManager);
        menuContext.setMinimapManager(minimapManager);
        menuContext.setQuestManager(questManager);
        menuContext.setWorldMemoryManager(worldMemoryManager);

        levelManager.wire(menuContext);
        worldMemoryManager.wire(menuContext);
        questManager.wire(menuContext);
        minimapManager.wire(menuContext);
        objectManager.wire(menuContext);
        enemyManager.wire(menuContext);
        projectileManager.wire(menuContext);
        spellManager.wire(menuContext);
        lightManager.wire(menuContext);

        this.player = new Player(PLAYER_X, PLAYER_Y, PLAYER_WIDTH, PLAYER_HEIGHT, menuContext);
        menuContext.setPlayer(player);
        this.timeCycleManager.setLockedToNight(true);

        initMenuLevel();
    }

    private void initMenuLevel() {
        levelManager.loadLevelById(MENU_LEVEL_ID);
        Level menuLevel = levelManager.getCurrentLevel();

        player.loadLvlData(menuLevel.getLvlData());
        player.setSpawn(menuLevel.getPlayerSpawn(LvlTriggerType.SPAWN_A));
        enemyManager.loadEnemies(menuLevel);
        objectManager.loadObjects(menuLevel);

        effectManager.setAmbientEffectsActive(true);
        effectManager.reinitializeAmbientParticles(GAME_WIDTH, GAME_HEIGHT);
        rainManager.startRaining();
    }

    public void update() {
        Level current = levelManager.getCurrentLevel();
        if (current == null) return;

        player.update();
        objectManager.update(current.getLvlData(), player);
        updateNightStorm();
        lightManager.update(timeCycleManager);
        effectManager.updateTimeOfDay(timeCycleManager);
        effectManager.update();
        rainManager.update();
    }

    private void updateNightStorm() {
        if (stormFlashAlpha > 0.0f) {
            stormFlashAlpha = Math.max(0.0f, stormFlashAlpha - 0.015f);
        }

        if (doubleFlashTimer > 0) {
            doubleFlashTimer--;
            if (doubleFlashTimer == 0) {
                lightManager.setCurrentAmbientAlpha(40);
                stormFlashAlpha = 0.25f;
                doubleFlashTimer = -1;
            }
        }

        lightningCooldown--;
        if (lightningCooldown <= 0) {
            lightManager.setCurrentAmbientAlpha(75);
            stormFlashAlpha = 0.18f;
            if (rand.nextBoolean()) {
                doubleFlashTimer = 25 + rand.nextInt(20);
            }
            lightningCooldown = 1800 + rand.nextInt(1600);
        }
    }

    public void render(Graphics g) {
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, GAME_WIDTH, GAME_HEIGHT);

        BufferedImage bg = levelManager.getCurrentBackground();
        if (bg != null) {
            g.drawImage(bg, 0, 0, GAME_WIDTH, GAME_HEIGHT, null);
        }

        effectManager.renderAmbientEffects(g, 0, 0);
        rainManager.render(g);
        levelManager.render(g, 0, 0);
        objectManager.render(g, 0, 0);
        lightManager.render(g, 0, 0);
        effectManager.renderBackgroundEffects(g, 0, 0);
        effectManager.renderAmbientEffectsAbove(g, 0, 0);
        player.render(g, 0, 0);
        objectManager.secondRender(g, 0, 0);
        lightManager.renderPostProcessing(g);
        if (stormFlashAlpha > 0.01f) {
            g.setColor(new Color(175, 210, 255, (int) (stormFlashAlpha * 255)));
            g.fillRect(0, 0, GAME_WIDTH, GAME_HEIGHT);
        }
        effectManager.renderForegroundEffects(g, 0, 0);
    }
}