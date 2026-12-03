package platformer.gameplay.projectiles;

import platformer.engine.audio.Audio;
import platformer.engine.core.GameContext;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.effects.HitStopEvent;
import platformer.vfx.effects.particles.DustType;
import platformer.gameplay.entities.Cooldown;
import platformer.gameplay.entities.player.Player;
import platformer.gameplay.entities.player.PlayerAction;

import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static platformer.engine.physics.CollisionDetector.isProjectileHitLevel;
import static platformer.shared.constants.Constants.SCALE;
import static platformer.shared.constants.Constants.scale;

/**
 * Manages all projectiles in the game, including updates, arena shield deflection, terrain hits, and rendering.
 */
public class ProjectileManager {

    private static final Color DEFLECT_EMERALD = new Color(115, 255, 180);

    private GameContext context;
    private final List<Projectile> projectiles = new ArrayList<>();

    public void wire(GameContext context) {
        this.context = context;
    }

    // Core
    public void update(int[][] lvlData, Player player) {
        projectiles.removeIf(projectile -> !projectile.isAlive());
        boolean inRoricArena = context.getLevelManager() != null && context.getLevelManager().isInArena();
        boolean playerShielding = player.checkAction(PlayerAction.BLOCK) || player.checkAction(PlayerAction.CAN_BLOCK);
        Rectangle2D.Double shieldCatchBox = null;
        if (inRoricArena && playerShielding) {
            Rectangle2D.Double pBox = player.getHitBox();
            double pad = 8.0 * SCALE;
            shieldCatchBox = new Rectangle2D.Double(pBox.x - pad, pBox.y - 4.0 * SCALE, pBox.width + pad * 2.0, pBox.height + 6.0 * SCALE);
        }

        List<Projectile> snapshot = new ArrayList<>(projectiles);
        for (Projectile projectile : snapshot) {
            if (!projectile.isAlive()) continue;

            projectile.update(player, context.getObjectManager(), lvlData);
            if (!projectile.isAlive()) continue;

            if (shieldCatchBox != null && projectile.isDeflectableByArenaShield() && projectile.isHarmful() && projectile.getShapeBounds().intersects(shieldCatchBox)) {
                handleRoricShieldDeflect(projectile, player);
                continue;
            }

            if (projectile.canHitPlayer() && projectile.isHarmful() && projectile.getShapeBounds().intersects(player.getHitBox())) {
                projectile.onPlayerHit(player, context);
            }
            else if (isProjectileHitLevel(lvlData, projectile)) {
                projectile.setAlive(false);
            }
            else if (projectile.isPlayerProjectile()) {
                context.getObjectManager().getObjectBreakHandler().checkProjectileBreak(projectiles);
            }
        }
        context.getEnemyManager().checkEnemyProjectileHit(projectiles);
    }

    private void handleRoricShieldDeflect(Projectile projectile, Player player) {
        projectile.setAlive(false);

        Audio.getInstance().getAudioPlayer().playBlockSound("Player");
        EventBus.getInstance().publish(new HitStopEvent(5));

        Rectangle2D bounds = projectile.getShapeBounds().getBounds2D();
        double wx = bounds.getCenterX();
        double wy = bounds.getCenterY();
        int sx = (int) wx - context.getCamera().getXOffset();
        int sy = (int) wy - context.getCamera().getYOffset();

        context.getScreenEffectsManager().triggerShake(8, 4.5);
        context.getScreenEffectsManager().triggerShockwave(sx, sy, scale(50), 16, DEFLECT_EMERALD);
        context.getEffectManager().spawnDustParticles(wx, wy, 12, DustType.IMPACT_SPARK, player.getFlipSign(), null);

        player.getCooldown()[Cooldown.BLOCK.ordinal()] = 0;
        player.changeStamina(8);
        context.getEffectManager().spawnDamageNumber("DEFLECT!", wx, player.getHitBox().y - 6 * SCALE, DEFLECT_EMERALD);
    }

    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        List<Projectile> projectilesSnapshot = new ArrayList<>(projectiles);
        for (Projectile p : projectilesSnapshot) {
            if (p.isAlive()) p.render(g, xLevelOffset, yLevelOffset);
        }
    }

    /**
     * Checks if a player's attack box intersects with any projectiles.
     * If the player has the deflect perk, the intersecting projectile is destroyed.
     *
     * @param attackBox The player's attack hitbox.
     */
    public void checkProjectileDeflect(Rectangle2D.Double attackBox) {
        if (!context.getPlayer().getStats().getPerks().isDeflect()) return;
        projectiles.stream()
                .filter(projectile -> projectile.isAlive() && projectile.isDeflectableBySword() && projectile.getShapeBounds().intersects(attackBox))
                .forEach(projectile -> {
                    projectile.setAlive(false);
                    context.getPlayer().changeStamina(8);
                });
    }

    public void addProjectile(Projectile p) {
        if (p != null) this.projectiles.add(p);
    }

    public void addProjectiles(Projectile[] projectiles) {
        if (projectiles != null) {
            this.projectiles.addAll(Arrays.asList(projectiles));
        }
    }

    public void reset() {
        projectiles.clear();
    }
}