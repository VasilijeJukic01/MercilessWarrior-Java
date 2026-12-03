package platformer.engine.core;

import lombok.Getter;
import lombok.Setter;
import platformer.gameplay.combat.CombatSequenceManager;
import platformer.world.cutscene.CutsceneManager;
import platformer.world.dialogue.DialogueManager;
import platformer.vfx.effects.EffectManager;
import platformer.vfx.effects.RainManager;
import platformer.vfx.effects.ScreenEffectsManager;
import platformer.vfx.effects.TimeCycleManager;
import platformer.vfx.effects.decorations.DecorationEffectManager;
import platformer.vfx.effects.lighting.LightManager;
import platformer.vfx.effects.weather.WeatherManager;
import platformer.gameplay.entities.enemies.EnemyManager;
import platformer.gameplay.entities.player.Player;
import platformer.world.gameObjects.ObjectManager;
import platformer.world.levels.LevelManager;
import platformer.world.levels.interior.InteriorManager;
import platformer.world.minimap.MinimapManager;
import platformer.gameplay.perks.PerksManager;
import platformer.gameplay.projectiles.ProjectileManager;
import platformer.world.quests.QuestManager;
import platformer.gameplay.spells.SpellManager;
import platformer.world.tutorial.TutorialManager;
import platformer.world.state.WorldMemoryManager;
import platformer.world.state.WorldTransitionCoordinator;
import platformer.platform.service.multiplayer.MultiplayerManager;
import platformer.engine.state.types.GameState;
import platformer.ui.overlays.OverlayManager;
import platformer.engine.view.Camera;

/**
 * A service provider class that holds references to all major game systems and managers.
 * This is used to manage dependencies cleanly via dependency injection, avoiding long constructor parameter lists.
 */
@Getter
@Setter
public final class GameContext {
    private GameClock gameClock;
    private GameState gameState;
    private LevelManager levelManager;
    private InteriorManager interiorManager;
    private EffectManager effectManager;
    private RainManager rainManager;
    private EnemyManager enemyManager;
    private ObjectManager objectManager;
    private ProjectileManager projectileManager;
    private SpellManager spellManager;
    private LightManager lightManager;
    private TimeCycleManager timeCycleManager;
    private MinimapManager minimapManager;
    private PerksManager perksManager;
    private QuestManager questManager;
    private TutorialManager tutorialManager;
    private ScreenEffectsManager screenEffectsManager;
    private DialogueManager dialogueManager;
    private OverlayManager overlayManager;
    private MultiplayerManager multiplayerManager;
    private WorldMemoryManager worldMemoryManager;
    private Camera camera;
    private WorldTransitionCoordinator worldTransitionCoordinator;
    private CutsceneManager cutsceneManager;
    private CombatSequenceManager combatSequenceManager;
    private DecorationEffectManager decorationEffectManager;
    private WeatherManager weatherManager;
    private Player player;
}