package platformer.world.state;

import lombok.Getter;
import platformer.engine.core.GameClock;
import platformer.engine.core.GameContext;
import platformer.gameplay.combat.CombatSequenceManager;
import platformer.vfx.effects.EffectManager;
import platformer.vfx.effects.RainManager;
import platformer.vfx.effects.TimeCycleManager;
import platformer.vfx.effects.decorations.DecorationEffectManager;
import platformer.vfx.effects.lighting.LightManager;
import platformer.vfx.effects.weather.WeatherManager;
import platformer.gameplay.entities.enemies.EnemyManager;
import platformer.gameplay.entities.player.Player;
import platformer.gameplay.entities.player.PlayerUltimateHandler;
import platformer.world.gameObjects.ObjectManager;
import platformer.world.levels.BiomeManager;
import platformer.world.levels.LevelManager;
import platformer.world.levels.LvlTriggerType;
import platformer.world.levels.info.RoomData;
import platformer.gameplay.projectiles.ProjectileManager;
import platformer.world.quests.QuestManager;
import platformer.gameplay.spells.SpellManager;

import java.awt.*;
import java.awt.image.BufferedImage;

import static platformer.shared.constants.Constants.*;

/**
 * Encapsulates all the active entities, objects, and environmental systems of a level.
 * Acts as a container for the game's interactive world, handling collective update and render calls.
 */
@Getter
public class GameWorld {

    private final GameClock gameClock;
    private final Player player;
    private final LevelManager levelManager;
    private final ObjectManager objectManager;
    private final EnemyManager enemyManager;
    private final ProjectileManager projectileManager;
    private final SpellManager spellManager;
    private final EffectManager effectManager;
    private final RainManager rainManager;
    private final WeatherManager weatherManager;
    private final TimeCycleManager timeCycleManager;
    private final LightManager lightManager;
    private final QuestManager questManager;
    private final WorldMemoryManager worldMemoryManager;
    private final DecorationEffectManager decorationEffectManager;
    private final CombatSequenceManager combatSequenceManager;

    public GameWorld(GameContext context) {
        this.gameClock = context.getGameClock();
        this.levelManager = context.getLevelManager();
        this.effectManager = context.getEffectManager();
        this.rainManager = context.getRainManager();
        this.weatherManager = context.getWeatherManager();
        this.enemyManager = context.getEnemyManager();
        this.objectManager = context.getObjectManager();
        this.projectileManager = context.getProjectileManager();
        this.spellManager = context.getSpellManager();
        this.lightManager = context.getLightManager();
        this.timeCycleManager = context.getTimeCycleManager();
        this.questManager = context.getQuestManager();
        this.worldMemoryManager = context.getWorldMemoryManager();
        this.decorationEffectManager = context.getDecorationEffectManager();
        this.combatSequenceManager = context.getCombatSequenceManager();

        this.player = new Player(PLAYER_X, PLAYER_Y, PLAYER_WIDTH, PLAYER_HEIGHT, context);
        context.setPlayer(this.player);
        this.player.loadLvlData(levelManager.getCurrentLevel().getLvlData());
        this.player.setSpawn(levelManager.getCurrentLevel().getPlayerSpawn(LvlTriggerType.SPAWN_B));

        loadStartLevel();
    }

    private void loadStartLevel() {
        this.enemyManager.loadEnemies(levelManager.getCurrentLevel());
        this.objectManager.loadObjects(levelManager.getCurrentLevel());
        reinitializeParticles();
        this.decorationEffectManager.rebuildForCurrentLevel();
        this.weatherManager.onRoomChanged(levelManager.getCurrentRoomData(), false, false);
        this.weatherManager.snapToTarget();
    }

    public void reinitializeParticles() {
        RoomData roomData = levelManager.getCurrentRoomData();
        boolean particlesEnabled = roomData == null || roomData.getAmbientParticlesEnabled() == null || roomData.getAmbientParticlesEnabled();
        effectManager.setAmbientEffectsActive(particlesEnabled);

        if (particlesEnabled) {
            int levelWidth = levelManager.getCurrentLevel().getLevelTilesWidth() * TILES_SIZE;
            int levelHeight = levelManager.getCurrentLevel().getLevelTilesHeight() * TILES_SIZE;
            effectManager.reinitializeAmbientParticles(levelWidth, levelHeight);
            boolean isStormPeak = BiomeManager.getInstance().isStormMode(roomData);
            effectManager.setStormPeakMode(isStormPeak);
        }
    }

    public void update() {
        if (gameClock != null) gameClock.tick();
        if (updateSpecial()) return;
        levelManager.updateDecorationSway();
        levelManager.updateGrassInteraction(player);
        enemyManager.update(levelManager.getCurrentLevel().getLvlData(), player, objectManager.getActiveFollower());
        objectManager.update(levelManager.getCurrentLevel().getLvlData(), player);
        projectileManager.update(levelManager.getCurrentLevel().getLvlData(), player);
        timeCycleManager.update();
        weatherManager.update();
        lightManager.update(timeCycleManager);
        spellManager.update();
        effectManager.updateTimeOfDay(timeCycleManager);
        decorationEffectManager.update();
        effectManager.update();
        rainManager.update();
    }

    private boolean updateSpecial() {
        if (combatSequenceManager.updateAndCheckWorldFreeze(player, levelManager)) {
            if (combatSequenceManager.shouldFreezeWorldVisuals()) {
                lightManager.update(timeCycleManager);
                effectManager.updateCombatEffectsOnly();
            }
            else {
                updateAmbientVisualsOnly();
            }
            return true;
        }
        player.update();
        if (player.getUltimateHandler().isActive()) {
            lightManager.update(timeCycleManager);
            if (player.getUltimateHandler().getState() != PlayerUltimateHandler.State.TARGETING) {
                effectManager.updateCombatEffectsOnly();
            }
            return true;
        }
        return false;
    }

    private void updateAmbientVisualsOnly() {
        weatherManager.update();
        lightManager.update(timeCycleManager);
        effectManager.update();
        rainManager.update();
    }

    public void render(Graphics g, int xLevelOffset, int yLevelOffset, boolean isDarkPhase) {
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, GAME_WIDTH, GAME_HEIGHT);
        renderBackground(xLevelOffset, yLevelOffset, g);

        effectManager.renderAmbientEffects(g, xLevelOffset, yLevelOffset);
        weatherManager.renderBackground(g, xLevelOffset, yLevelOffset);
        rainManager.render(g);
        levelManager.renderBackgroundLayers(g, xLevelOffset, yLevelOffset);
        objectManager.render(g, xLevelOffset, yLevelOffset);
        levelManager.renderForegroundTerrain(g, xLevelOffset, yLevelOffset);
        if (isDarkPhase) {
            enemyManager.render(g, xLevelOffset, yLevelOffset);
            projectileManager.render(g, xLevelOffset, yLevelOffset);
        }
        lightManager.render(g, xLevelOffset, yLevelOffset);
        effectManager.renderBackgroundEffects(g, xLevelOffset, yLevelOffset);
        if (!isDarkPhase) enemyManager.render(g, xLevelOffset, yLevelOffset);
        player.render(g, xLevelOffset, yLevelOffset);
        objectManager.secondRender(g, xLevelOffset, yLevelOffset);
        lightManager.renderPostProcessing(g);
        effectManager.renderAmbientEffectsAbove(g, xLevelOffset, yLevelOffset);
        decorationEffectManager.render(g, xLevelOffset, yLevelOffset);
        weatherManager.renderForeground(g, xLevelOffset, yLevelOffset);
        if (!isDarkPhase) projectileManager.render(g, xLevelOffset, yLevelOffset);
        spellManager.render(g, xLevelOffset, yLevelOffset);
        effectManager.renderForegroundEffects(g, xLevelOffset, yLevelOffset);
        player.getUltimateHandler().render(g, xLevelOffset, yLevelOffset);
        combatSequenceManager.render(g, xLevelOffset, yLevelOffset);
        renderLevelBoundsFraming(g, xLevelOffset, yLevelOffset);
    }

    /**
     * Masks empty viewport margins outside narrow vertical or compact rooms with black borders.
     */
    private void renderLevelBoundsFraming(Graphics g, int xLevelOffset, int yLevelOffset) {
        int levelPixelW = levelManager.getCurrentLevel().getLevelTilesWidth() * TILES_SIZE;
        int levelPixelH = levelManager.getCurrentLevel().getLevelTilesHeight() * TILES_SIZE;

        g.setColor(Color.BLACK);
        if (levelPixelW < GAME_WIDTH) {
            int leftMargin = Math.max(0, -xLevelOffset);
            int rightStart = Math.max(0, levelPixelW - xLevelOffset);
            if (leftMargin > 0) g.fillRect(0, 0, leftMargin, GAME_HEIGHT);
            if (rightStart < GAME_WIDTH) g.fillRect(rightStart, 0, GAME_WIDTH - rightStart, GAME_HEIGHT);
        }
        if (levelPixelH < GAME_HEIGHT) {
            int topMargin = Math.max(0, -yLevelOffset);
            int bottomStart = Math.max(0, levelPixelH - yLevelOffset);
            if (topMargin > 0) g.fillRect(0, 0, GAME_WIDTH, topMargin);
            if (bottomStart < GAME_HEIGHT) g.fillRect(0, bottomStart, GAME_WIDTH, GAME_HEIGHT - bottomStart);
        }
    }

    private void renderBackground(int xLevelOffset, int yLevelOffset, Graphics g) {
        BufferedImage bg = levelManager.getCurrentBackground();
        RoomData roomData = levelManager.getCurrentRoomData();
        if (roomData != null && "Invisible".equalsIgnoreCase(roomData.getEffectiveTileset())) {
            int levelW = levelManager.getCurrentLevel().getLevelTilesWidth() * TILES_SIZE;
            int levelH = levelManager.getCurrentLevel().getLevelTilesHeight() * TILES_SIZE;
            g.drawImage(bg, -xLevelOffset, -yLevelOffset, levelW, levelH, null);
        }
        else {
            double parallaxScale = 1.15;
            int drawW = (int) (GAME_WIDTH * parallaxScale);
            int drawH = (int) (GAME_HEIGHT * parallaxScale);
            int rawMaxX = levelManager.getCurrentLevel().getXMaxLevelOffset();
            int rawMaxY = levelManager.getCurrentLevel().getYMaxLevelOffset();

            double progressX = (rawMaxX <= 0) ? 0.5 : Math.min(1.0, Math.max(0.0, (double) xLevelOffset / rawMaxX));
            double progressY = (rawMaxY <= 0) ? 0.5 : Math.min(1.0, Math.max(0.0, (double) yLevelOffset / rawMaxY));
            int bgX = (int) -((drawW - GAME_WIDTH) * progressX);
            int bgY = (int) -((drawH - GAME_HEIGHT) * progressY);

            g.drawImage(bg, bgX, bgY, drawW, drawH, null);
        }
    }

    /**
     * Resets transient combat, particle, weather, and lighting state without touching persistent progression.
     */
    public void clearTransientEffects() {
        projectileManager.reset();
        spellManager.reset();
        effectManager.reset();
        lightManager.reset();
        rainManager.reset();
        weatherManager.reset();
        timeCycleManager.reset();
        decorationEffectManager.reset();
        combatSequenceManager.reset();
    }

    public void reset() {
        worldMemoryManager.reset();
        objectManager.reset();
        enemyManager.reset();
        player.reset();
        clearTransientEffects();
        reinitializeParticles();
    }
}