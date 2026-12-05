package platformer.vfx.particles.dust;

import platformer.gameplay.entities.Entity;
import platformer.vfx.particles.dust.behaviors.boss.*;
import platformer.vfx.particles.dust.behaviors.combat.*;
import platformer.vfx.particles.dust.behaviors.movement.*;
import platformer.vfx.particles.dust.behaviors.world.HerbCutBehavior;
import platformer.vfx.particles.dust.behaviors.world.JumpPadBehavior;
import platformer.vfx.particles.dust.behaviors.world.WaterSplashBehavior;

import java.util.HashMap;
import java.util.Map;

/**
 * A factory for creating {@link DustParticle} instances with appropriate behaviors.
 * <p>
 * This class uses the Factory and Strategy patterns.
 * It encapsulates the logic for selecting the correct {@link ParticleBehavior} for a given {@link DustType}.
 * It also caches stateless behavior objects to improve performance by reducing object instantiation.
 */
public class ParticleFactory {

    private static final Map<DustType, ParticleBehavior> behaviorCache = new HashMap<>();

    static {
        behaviorCache.put(DustType.IMPACT, new ImpactBehavior());
        behaviorCache.put(DustType.RUNNING, new RunningBehavior());
        behaviorCache.put(DustType.DASH, new DashBehavior());
        behaviorCache.put(DustType.DOUBLE_JUMP, new DoubleJumpBehavior());
        behaviorCache.put(DustType.WALL_SLIDE, new WallSlideBehavior());
        behaviorCache.put(DustType.WALL_JUMP, new WallJumpBehavior());
        behaviorCache.put(DustType.IMPACT_SPARK, new ImpactSparkBehavior());
        behaviorCache.put(DustType.CRITICAL_HIT, new CriticalHitBehavior());
        behaviorCache.put(DustType.PLAYER_HIT, new PlayerHitBehavior());
        behaviorCache.put(DustType.BLOCK_SPARK, new BlockSparkBehavior());
        behaviorCache.put(DustType.PARRY_SKID, new ParrySkidBehavior());
        behaviorCache.put(DustType.SW_TELEPORT, new TeleportBehavior());
        behaviorCache.put(DustType.SW_CHANNELING_AURA, new ChannelingAuraBehavior());
        behaviorCache.put(DustType.SW_AURA_PULSE, new AuraPulseBehavior());
        behaviorCache.put(DustType.SW_AURA_CRACKLE, new AuraCrackleBehavior());
        behaviorCache.put(DustType.SW_DASH_SLASH, new DashSlashBehavior());
        behaviorCache.put(DustType.JUMP_PAD, new JumpPadBehavior());
        behaviorCache.put(DustType.THUNDERBOLT_AURA, new MythicAuraBehavior());
        behaviorCache.put(DustType.HERB_CUT, new HerbCutBehavior());
        behaviorCache.put(DustType.ETHEREAL_DASH, new EtherealDashBehavior());
        behaviorCache.put(DustType.RORIC_TELEPORT_OUT, new RoricTeleportOutBehavior());
        behaviorCache.put(DustType.RORIC_TELEPORT_IN, new RoricTeleportInBehavior());
        behaviorCache.put(DustType.RORIC_BEAM_CHARGE, new BeamChargeBehavior());
        behaviorCache.put(DustType.CELESTIAL_AURA, new CelestialAuraBehavior());
        behaviorCache.put(DustType.RORIC_SUMMON, new RoricSummonBehavior());
        behaviorCache.put(DustType.WATER_SPLASH, new WaterSplashBehavior());
        behaviorCache.put(DustType.PLAYER_BURN, new PlayerBurnBehavior());
    }

    /**
     * Creates and initializes a DustParticle.
     *
     * @param x The initial x-coordinate.
     * @param y The initial y-coordinate.
     * @param size The size of the particle.
     * @param type The {@link DustType} which determines the particle's behavior.
     * @param playerFlipSign The direction the player is facing (-1 for left, 1 for right).
     * @param target An optional target entity for behaviors that track an entity (like auras).
     * @return A fully initialized DustParticle instance.
     */
    public static DustParticle createParticle(int x, int y, int size, DustType type, int playerFlipSign, Entity target) {
        ParticleBehavior behavior = behaviorCache.get(type);
        // Fallback
        if (behavior == null) behavior = new ImpactBehavior();
        return new DustParticle(x, y, size, type, behavior, target, playerFlipSign);
    }
}