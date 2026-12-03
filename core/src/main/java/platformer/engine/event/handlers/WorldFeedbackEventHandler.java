package platformer.engine.event.handlers;

import platformer.engine.core.GameContext;
import platformer.engine.event.events.world.JumpPadLaunchedEvent;
import platformer.vfx.particles.dust.DustType;

import java.awt.*;

import static platformer.shared.constants.Constants.TILES_SIZE;
import static platformer.shared.constants.Constants.scale;

/**
 * Centralized feedback handler that translates world-object events into camera-aware screen effects,
 * dynamic terrain light pulses, particle bursts, and foliage shockwaves.
 */
public class WorldFeedbackEventHandler {

    private static final Color JUMP_PAD_SHOCKWAVE_OUTER = new Color(65, 232, 255);
    private static final Color JUMP_PAD_SHOCKWAVE_INNER = new Color(215, 252, 255);
    private static final Color JUMP_PAD_LIGHT_COLOR = new Color(65, 230, 255);

    private final GameContext context;

    public WorldFeedbackEventHandler(GameContext context) {
        this.context = context;
    }

    /**
     * Dispatches particles, shockwave rings, upward camera kick, terrain bounce light, and foliage whip
     * when a Jump Pad launches the player.
     */
    public void onJumpPadLaunched(JumpPadLaunchedEvent event) {
        if (event == null || context == null) return;

        double wx = event.worldX();
        double wy = event.worldY();

        if (context.getEffectManager() != null) {
            context.getEffectManager().spawnDustParticles(wx, wy, 14, DustType.JUMP_PAD, 0, null);
        }
        if (context.getScreenEffectsManager() != null && context.getCamera() != null) {
            int sx = (int) Math.round(wx - context.getCamera().getXOffset());
            int sy = (int) Math.round(wy - context.getCamera().getYOffset());
            context.getScreenEffectsManager().triggerShockwave(sx, sy, scale(72), 20, JUMP_PAD_SHOCKWAVE_OUTER);
            context.getScreenEffectsManager().triggerShockwave(sx, sy, scale(38), 13, JUMP_PAD_SHOCKWAVE_INNER);
            context.getScreenEffectsManager().triggerDirectionalShake(0.0, -1.0, 4.4);
        }
        if (context.getLightManager() != null) {
            context.getLightManager().triggerCombatLightPulse(wx, wy, scale(105), JUMP_PAD_LIGHT_COLOR, 26, 0.90f);
        }
        if (context.getLevelManager() != null) {
            context.getLevelManager().triggerFoliageShockwave(wx, wy, TILES_SIZE * 2.8, 0.34);
        }
    }
}