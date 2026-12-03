package platformer.gameplay.combat.types;

import platformer.engine.animation.Anim;
import platformer.engine.audio.Audio;
import platformer.engine.audio.types.Sound;
import platformer.engine.core.GameContext;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.effects.HitStopEvent;
import platformer.gameplay.combat.CombatSequence;
import platformer.vfx.effects.particles.DustType;
import platformer.gameplay.entities.Cooldown;
import platformer.gameplay.entities.Direction;
import platformer.gameplay.entities.enemies.boss.Roric;
import platformer.gameplay.entities.enemies.boss.roric.RoricPhaseManager;
import platformer.gameplay.entities.enemies.boss.roric.RoricState;
import platformer.gameplay.entities.player.Player;
import platformer.gameplay.entities.player.PlayerAction;
import platformer.engine.physics.CollisionDetector;
import platformer.ui.buttons.UIButtonRenderer;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static platformer.shared.constants.Constants.*;

/**
 * Playable finale climax minigame:
 * Roric levitates in the upper-center sky charging a massive Emerald Tempest Nova anchored by 6 floating Spirit Prisms.
 * Ride the patrolling Emerald Hurricane sky-high and chain dash/slash resets across all 6 prisms before the Nova bursts.
 */
public class RoricTempestNova implements CombatSequence {

    private enum State {
        INACTIVE,
        INTRO_RISE,
        ACTIVE_BLITZ,
        IMPLOSION_WIN,
        DETONATION_FAIL
    }

    private static class SpiritPrism {
        final double worldX, worldY;
        final double phaseOffset;
        boolean alive = true;
        int shatterFlash = 0;

        SpiritPrism(double worldX, double worldY, double phaseOffset) {
            this.worldX = worldX;
            this.worldY = worldY;
            this.phaseOffset = phaseOffset;
        }
    }

    private static class WindTwister {
        final double minX, maxX;
        double worldX;
        double patrolPhase;
        final double patrolSpeed;
        int launchFlareTick = 0;

        WindTwister(double minX, double maxX, double initialPhase, double patrolSpeed) {
            this.minX = minX;
            this.maxX = maxX;
            this.patrolPhase = initialPhase;
            this.patrolSpeed = patrolSpeed;
            updatePosition();
        }

        void update() {
            patrolPhase += patrolSpeed;
            if (launchFlareTick > 0) launchFlareTick--;
            updatePosition();
        }

        private void updatePosition() {
            double t = 0.5 + 0.5 * Math.sin(patrolPhase);
            this.worldX = minX + t * (maxX - minX);
        }
    }

    private static class NovaRay {
        final double angleRad;
        int tick = 0;
        boolean hitPlayer = false;

        NovaRay(double angleRad) {
            this.angleRad = angleRad;
        }
    }

    private static final int INTRO_TICKS = 34;
    private static final int MAX_CHARGE_TICKS = 1850;
    private static final int IMPLOSION_TICKS = 32;
    private static final int DETONATION_TICKS = 28;
    private static final int RAY_TELEGRAPH_TICKS = 74;
    private static final int RAY_ACTIVE_TICKS = 18;
    private static final int RAY_SPAWN_INTERVAL = 148;
    private static final int RAY_HIT_GRACE_TICKS = 45;

    private static final double TWISTER_LAUNCH_SPEED = -3.15 * SCALE;
    private static final double PRISM_BOUNCE_SPEED = -2.10 * SCALE;
    private static final double JUMP_CUT_COMPENSATION = 0.044 * SCALE;

    private static final Color EMERALD_BRIGHT = new Color(90, 255, 165);
    private static final Color EMERALD_TWISTER = new Color(80, 245, 132);
    private static final Color GOLD_BRIGHT = new Color(255, 215, 65);
    private static final Color CRIMSON_WARN = new Color(255, 70, 90);

    private GameContext context;
    private final Random rand = new Random();

    private State state = State.INACTIVE;
    private Roric roric;
    private int stateTick = 0;
    private double novaChargeTicks = 0.0;
    private int rayCooldown = 80;
    private int rayHitGraceTicks = 0;
    private int twisterLaunchCooldown = 0;
    private int launchGlideTicks = 0;
    private double animPhase = 0.0;

    private double arenaCenterX, arenaFloorY;
    private double novaCenterX, novaCenterY;
    private double rStartX, rStartY;

    private final List<SpiritPrism> prisms = new ArrayList<>();
    private WindTwister hurricane;
    private final List<NovaRay> activeRays = new ArrayList<>();
    private int shatteredCount = 0;

    public void wire(GameContext context) {
        this.context = context;
    }

    public boolean tryStart(Roric targetRoric) {
        if (context == null || state != State.INACTIVE || targetRoric == null || !targetRoric.isAlive()) {
            return false;
        }
        if (context.getCombatSequenceManager() != null && context.getCombatSequenceManager().hasActiveSequence()) {
            return false;
        }
        Player player = context.getPlayer();
        if (player == null || player.getCurrentHealth() <= 0) return false;
        if (player.getUltimateHandler() != null && player.getUltimateHandler().isActive()) return false;
        if (targetRoric.getPhaseManager().getCurrentPhase() != RoricPhaseManager.RoricPhase.FINALE) return false;

        this.roric = targetRoric;
        this.roric.setInCombatSequence(true);
        this.state = State.INTRO_RISE;
        this.stateTick = 0;
        this.novaChargeTicks = 0.0;
        this.rayCooldown = 95;
        this.rayHitGraceTicks = 0;
        this.twisterLaunchCooldown = 0;
        this.launchGlideTicks = 0;
        this.shatteredCount = 0;
        this.activeRays.clear();

        int[][] lvlData = context.getLevelManager().getCurrentLevel().getLvlData();
        double arenaW = lvlData.length * TILES_SIZE;
        this.arenaCenterX = arenaW * 0.5;
        this.arenaFloorY = CollisionDetector.getGroundY(arenaCenterX, Math.min(player.getHitBox().y, 5.0 * TILES_SIZE), lvlData);
        this.novaCenterX = arenaCenterX;
        this.novaCenterY = Math.max(TILES_SIZE * 2.5, arenaFloorY - (5.2 * TILES_SIZE));

        this.rStartX = roric.getHitBox().x;
        this.rStartY = roric.getHitBox().y;

        roric.getAttackHandler().interruptAndIdle();
        roric.setVisible(true);
        roric.setInAir(true);
        roric.setAirSpeed(0);
        roric.setXSpeed(0);

        context.getProjectileManager().reset();
        context.getSpellManager().reset();
        context.getEnemyManager().clearRoricClones();
        context.getLightManager().overrideAmbientDarkness(175);
        context.getRainManager().setStormIntensity(3.0);
        context.getScreenEffectsManager().triggerShake(16, 10.0);
        context.getScreenEffectsManager().triggerLightningStrobe(EMERALD_BRIGHT, 165, true);
        roric.getAudioHandler().playBeamCharge();

        buildSpiritPrisms();
        this.hurricane = new WindTwister(arenaCenterX - (6.8 * TILES_SIZE), arenaCenterX + (6.8 * TILES_SIZE), rand.nextBoolean() ? 0.0 : Math.PI, 0.009);
        return true;
    }

    private void buildSpiritPrisms() {
        prisms.clear();
        prisms.add(new SpiritPrism(arenaCenterX - (7.8 * TILES_SIZE), arenaFloorY - (2.1 * TILES_SIZE), 0.0));
        prisms.add(new SpiritPrism(arenaCenterX - (4.5 * TILES_SIZE), arenaFloorY - (4.3 * TILES_SIZE), 1.1));
        prisms.add(new SpiritPrism(arenaCenterX - (2.3 * TILES_SIZE), arenaFloorY - (8.7 * TILES_SIZE), 2.2));
        prisms.add(new SpiritPrism(arenaCenterX + (2.3 * TILES_SIZE), arenaFloorY - (8.7 * TILES_SIZE), 3.3));
        prisms.add(new SpiritPrism(arenaCenterX + (4.5 * TILES_SIZE), arenaFloorY - (4.3 * TILES_SIZE), 4.4));
        prisms.add(new SpiritPrism(arenaCenterX + (7.8 * TILES_SIZE), arenaFloorY - (2.1 * TILES_SIZE), 5.5));
    }

    @Override
    public boolean allowsPlayerFreeMovement() {
        return state == State.INTRO_RISE || state == State.ACTIVE_BLITZ;
    }

    @Override
    public void update() {
        if (state == State.INACTIVE) return;

        Player player = context.getPlayer();
        if (player == null || player.getCurrentHealth() <= 0 || roric == null || !roric.isAlive()) {
            reset();
            return;
        }

        try {
            roric.getPhaseManager().update();
            if (roric.getPhaseManager().getCurrentPhase() == RoricPhaseManager.RoricPhase.VICTORY) {
                finishNova(player, false);
                return;
            }

            animPhase += 0.11;
            if (rayHitGraceTicks > 0) rayHitGraceTicks--;
            if (twisterLaunchCooldown > 0) twisterLaunchCooldown--;
            for (SpiritPrism p : prisms) {
                if (p.shatterFlash > 0) p.shatterFlash--;
            }

            updateLaunchGlideCompensation(player);
            switch (state) {
                case INTRO_RISE -> updateIntroRise();
                case ACTIVE_BLITZ -> updateActiveBlitz(player);
                case IMPLOSION_WIN -> updateImplosionWin(player);
                case DETONATION_FAIL -> updateDetonationFail(player);
                default -> {}
            }
            context.getCamera().update(player);
        } catch (Exception e) {
            Logger.getInstance().notify("RoricTempestNova error: " + e.getMessage(), Message.ERROR);
            reset();
        }
    }

    private void updateLaunchGlideCompensation(Player player) {
        if (launchGlideTicks <= 0) return;
        launchGlideTicks--;
        if (!player.isInAir() || player.getAirSpeed() >= 0) {
            launchGlideTicks = 0;
            return;
        }
        if (!player.checkAction(PlayerAction.JUMP) && !player.checkAction(PlayerAction.DASH)) {
            player.setAirSpeed(player.getAirSpeed() - JUMP_CUT_COMPENSATION);
        }
    }

    private void updateIntroRise() {
        stateTick++;
        if (hurricane != null) hurricane.update();

        double t = Math.min(1.0, (double) stateTick / INTRO_TICKS);
        double eased = 1.0 - Math.pow(1.0 - t, 3);
        double targetX = novaCenterX - roric.getHitBox().width * 0.5;
        double targetY = novaCenterY - roric.getHitBox().height * 0.5;

        roric.getHitBox().x = rStartX + (targetX - rStartX) * eased;
        roric.getHitBox().y = rStartY + (targetY - rStartY) * eased;
        roric.setCinematicPose(Anim.JUMP_FALL, 5, Direction.LEFT, true);

        if (stateTick >= INTRO_TICKS) {
            state = State.ACTIVE_BLITZ;
            stateTick = 0;
            Audio.getInstance().getAudioPlayer().playSound(Sound.ANITA_WIND_SPELL);
        }
    }

    private void updateActiveBlitz(Player player) {
        stateTick++;
        novaChargeTicks += 1.0;

        double bob = Math.sin(animPhase * 0.65) * (3.5 * SCALE);
        roric.getHitBox().x = novaCenterX - roric.getHitBox().width * 0.5;
        roric.getHitBox().y = novaCenterY - roric.getHitBox().height * 0.5 + bob;
        roric.setCinematicPose(Anim.IDLE, (stateTick / 8) % 8, player.getHitBox().getCenterX() < novaCenterX ? Direction.LEFT : Direction.RIGHT, true);

        updateHurricane(player);
        checkPrismShatters(player);
        updateNovaRays(player);

        if (shatteredCount >= prisms.size()) {
            this.state = State.IMPLOSION_WIN;
            this.stateTick = 0;
            this.activeRays.clear();
            return;
        }
        if (novaChargeTicks >= MAX_CHARGE_TICKS) {
            this.state = State.DETONATION_FAIL;
            this.stateTick = 0;
            this.activeRays.clear();
        }
    }

    private void updateHurricane(Player player) {
        if (hurricane == null) return;
        hurricane.update();
        if (twisterLaunchCooldown > 0) return;

        Rectangle2D.Double pBox = player.getHitBox();
        double twisterHalfW = 26.0 * SCALE;
        double twisterH = 124.0 * SCALE;
        Rectangle2D.Double twBox = new Rectangle2D.Double(hurricane.worldX - twisterHalfW, arenaFloorY - twisterH, twisterHalfW * 2.0, twisterH);

        if (twBox.intersects(pBox) && player.getAirSpeed() >= -0.6 * SCALE) {
            twisterLaunchCooldown = 44;
            launchGlideTicks = 142;
            hurricane.launchFlareTick = 22;

            player.launch(TWISTER_LAUNCH_SPEED);
            player.getCooldown()[Cooldown.DASH.ordinal()] = 0;
            player.getActionHandler().setDashCount(0);
            player.changeStamina(12.0);

            Audio.getInstance().getAudioPlayer().playSound(Sound.ANITA_WIND_SPELL);
            int sx = (int) hurricane.worldX - context.getCamera().getXOffset();
            int sy = (int) (arenaFloorY - 24 * SCALE) - context.getCamera().getYOffset();
            context.getScreenEffectsManager().triggerShockwave(sx, sy, scale(85), 20, EMERALD_TWISTER);
            context.getEffectManager().spawnDustParticles(hurricane.worldX, arenaFloorY - 14 * SCALE, 16, DustType.ETHEREAL_DASH, 0, player);
        }
    }

    private void checkPrismShatters(Player player) {
        boolean attacking = player.checkAction(PlayerAction.ATTACK);
        boolean dashing = player.checkAction(PlayerAction.DASH);
        if (!attacking && !dashing) return;

        Rectangle2D.Double pBox = player.getHitBox();
        Rectangle2D.Double aBox = player.getAttackBox();
        double pad = 28.0 * SCALE;
        for (SpiritPrism prism : prisms) {
            if (!prism.alive) continue;
            Rectangle2D.Double prismZone = new Rectangle2D.Double(prism.worldX - pad, prism.worldY - pad, pad * 2.0, pad * 2.0);
            boolean hit = (attacking && (aBox.intersects(prismZone) || pBox.intersects(prismZone))) || (dashing && pBox.intersects(prismZone));
            if (hit) {
                shatterPrism(prism, player);
                return;
            }
        }
    }

    private void shatterPrism(SpiritPrism prism, Player player) {
        prism.alive = false;
        prism.shatterFlash = 22;
        shatteredCount++;
        novaChargeTicks = Math.max(0.0, novaChargeTicks - (MAX_CHARGE_TICKS * 0.08));

        Audio.getInstance().getAudioPlayer().playBlockSound("Player");
        roric.getAudioHandler().playCloneShatter();
        EventBus.getInstance().publish(new HitStopEvent(7));

        int sx = (int) prism.worldX - context.getCamera().getXOffset();
        int sy = (int) prism.worldY - context.getCamera().getYOffset();
        context.getScreenEffectsManager().triggerShake(12, 8.5);
        context.getScreenEffectsManager().triggerShockwave(sx, sy, scale(95), 20, GOLD_BRIGHT);
        context.getScreenEffectsManager().triggerLightningStrobe(EMERALD_BRIGHT, 120, false);
        context.getEffectManager().spawnDustParticles(prism.worldX, prism.worldY, 24, DustType.CRITICAL_HIT, player.getFlipSign(), null);
        context.getEffectManager().spawnDustParticles(prism.worldX, prism.worldY, 16, DustType.IMPACT_SPARK, -player.getFlipSign(), null);

        player.getCooldown()[Cooldown.DASH.ordinal()] = 0;
        player.getActionHandler().setDashCount(0);
        player.changeStamina(18.0);
        if (player.isInAir()) {
            player.setAirSpeed(Math.min(player.getAirSpeed(), PRISM_BOUNCE_SPEED));
            launchGlideTicks = Math.max(launchGlideTicks, 92);
        }
        context.getEffectManager().spawnDamageNumber("SEAL SHATTERED! (" + shatteredCount + "/" + prisms.size() + ")", prism.worldX, prism.worldY - 12 * SCALE, GOLD_BRIGHT);
    }

    private void updateNovaRays(Player player) {
        rayCooldown--;
        if (rayCooldown <= 0) {
            rayCooldown = RAY_SPAWN_INTERVAL;
            double aimToPlayer = Math.atan2(player.getHitBox().getCenterY() - novaCenterY, player.getHitBox().getCenterX() - novaCenterX);
            activeRays.add(new NovaRay(aimToPlayer));
            double offset = (rand.nextBoolean() ? 1 : -1) * Math.toRadians(28 + rand.nextInt(16));
            activeRays.add(new NovaRay(aimToPlayer + offset));
        }

        double rayLen = 14.0 * TILES_SIZE;
        Rectangle2D.Double pBox = player.getHitBox();
        for (int i = activeRays.size() - 1; i >= 0; i--) {
            NovaRay ray = activeRays.get(i);
            ray.tick++;
            if (ray.tick == RAY_TELEGRAPH_TICKS) {
                roric.getAudioHandler().playBeamFire();
            }
            if (ray.tick >= RAY_TELEGRAPH_TICKS && ray.tick <= RAY_TELEGRAPH_TICKS + RAY_ACTIVE_TICKS) {
                if (!ray.hitPlayer && rayHitGraceTicks == 0 && !player.checkAction(PlayerAction.DASH)) {
                    double ex = novaCenterX + Math.cos(ray.angleRad) * rayLen;
                    double ey = novaCenterY + Math.sin(ray.angleRad) * rayLen;
                    Line2D.Double line = new Line2D.Double(novaCenterX, novaCenterY, ex, ey);
                    if (line.intersects(pBox)) {
                        ray.hitPlayer = true;
                        rayHitGraceTicks = RAY_HIT_GRACE_TICKS;
                        Audio.getInstance().getAudioPlayer().playHitSound();
                        context.getScreenEffectsManager().triggerShake(8, 5.5);
                        context.getScreenEffectsManager().triggerLightningStrobe(CRIMSON_WARN, 110, false);
                        context.getEffectManager().spawnDustParticles(pBox.getCenterX(), pBox.getCenterY(), 12, DustType.PLAYER_HIT, -player.getFlipSign(), player);
                        player.applyStatusDamage(-12.0);
                    }
                }
            }
            if (ray.tick > RAY_TELEGRAPH_TICKS + RAY_ACTIVE_TICKS + 10) {
                activeRays.remove(i);
            }
        }
    }

    private void updateImplosionWin(Player player) {
        stateTick++;
        if (stateTick == 10) {
            roric.getAudioHandler().playNovaShatter();
            EventBus.getInstance().publish(new HitStopEvent(14));
            context.getScreenEffectsManager().triggerShake(28, 15.0);
            context.getScreenEffectsManager().triggerLightningStrobe(GOLD_BRIGHT, 225, true);

            int sx = (int) novaCenterX - context.getCamera().getXOffset();
            int sy = (int) novaCenterY - context.getCamera().getYOffset();
            context.getScreenEffectsManager().triggerShockwave(sx, sy, scale(300), 34, GOLD_BRIGHT);
            context.getScreenEffectsManager().triggerShockwave(sx, sy, scale(180), 24, EMERALD_BRIGHT);
            context.getEffectManager().spawnDustParticles(novaCenterX, novaCenterY, 36, DustType.CRITICAL_HIT, 0, null);
            context.getEffectManager().spawnDamageNumber("TEMPEST NOVA SHATTERED!", novaCenterX, novaCenterY, GOLD_BRIGHT);

            player.changeHealth(30.0);
            player.changeStamina(50.0);
            player.getUltimateHandler().addCharge(30.0);
        }

        double t = Math.min(1.0, (double) stateTick / IMPLOSION_TICKS);
        double floorY = arenaFloorY - roric.getHitBox().height - 1;
        roric.getHitBox().y = novaCenterY + (floorY - novaCenterY) * (t * t);
        roric.setCinematicPose(Anim.JUMP_FALL, 12, Direction.LEFT, t < 1.0);

        if (stateTick >= IMPLOSION_TICKS) {
            finishNova(player, true);
        }
    }

    private void updateDetonationFail(Player player) {
        stateTick++;
        if (stateTick == 6) {
            Audio.getInstance().getAudioPlayer().playSound(Sound.LIGHTNING_1);
            EventBus.getInstance().publish(new HitStopEvent(10));
            context.getScreenEffectsManager().triggerShake(26, 14.0);
            context.getScreenEffectsManager().triggerLightningStrobe(EMERALD_BRIGHT, 230, true);
            int sx = (int) novaCenterX - context.getCamera().getXOffset();
            int sy = (int) novaCenterY - context.getCamera().getYOffset();
            context.getScreenEffectsManager().triggerShockwave(sx, sy, scale(320), 32, EMERALD_BRIGHT);
            player.applyStatusDamage(-20.0);
        }

        double t = Math.min(1.0, (double) stateTick / DETONATION_TICKS);
        double floorY = arenaFloorY - roric.getHitBox().height - 1;
        roric.getHitBox().y = novaCenterY + (floorY - novaCenterY) * (t * t);
        if (stateTick >= DETONATION_TICKS) {
            finishNova(player, false);
        }
    }

    private void finishNova(Player player, boolean playerWon) {
        if (roric != null) {
            roric.setInCombatSequence(false);
            roric.getHitBox().y = arenaFloorY - roric.getHitBox().height - 1;
            roric.setInAir(false);
            roric.setAirSpeed(0);
            roric.setXSpeed(0);
            roric.setState(RoricState.IDLE);
            roric.setEnemyAction(Anim.IDLE);
            roric.setAttackCooldown(playerWon ? 10.0 : 5.0);
        }

        context.getLightManager().overrideAmbientDarkness(150);
        this.state = State.INACTIVE;
        this.roric = null;
        this.prisms.clear();
        this.hurricane = null;
        this.activeRays.clear();
        this.launchGlideTicks = 0;
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (state == State.INACTIVE) return;

        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        if (state == State.INTRO_RISE || state == State.ACTIVE_BLITZ) {
            renderHurricane(g2d, xLevelOffset, yLevelOffset);
            renderPrismTethersAndCrystals(g2d, xLevelOffset, yLevelOffset);
            renderNovaRays(g2d, xLevelOffset, yLevelOffset);
            renderTempestNovaCore(g2d, xLevelOffset, yLevelOffset);
            renderObjectiveBanner(g2d);
        }

        g2d.dispose();
    }

    private void renderHurricane(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        if (hurricane == null) return;
        int floorY = (int) (arenaFloorY - yLevelOffset);
        double twisterH = 128.0 * SCALE;
        int cx = (int) (hurricane.worldX - xLevelOffset);
        float flare = hurricane.launchFlareTick / 22.0f;

        int crestR = scale(34 + flare * 16);
        RadialGradientPaint groundGlow = new RadialGradientPaint(
                new Point2D.Float(cx, floorY), crestR,
                new float[]{0.0f, 0.5f, 1.0f},
                new Color[]{new Color(145, 255, 230, (int) (155 + flare * 85)), new Color(35, 195, 123, 75), new Color(10, 80, 65, 0)}
        );
        g2d.setPaint(groundGlow);
        g2d.fillArc(cx - crestR, floorY - crestR / 2, crestR * 2, crestR, 0, 180);

        fillFadedFunnel(g2d, cx, floorY, twisterH, 12.0 * SCALE, 44.0 * SCALE, 8.0 * SCALE, 1.0, new Color(16, 118, 98, 125));
        fillFadedFunnel(g2d, cx, floorY, twisterH, 7.5 * SCALE, 29.0 * SCALE, 6.5 * SCALE, 1.45, new Color(72, 238, 210, (int) (140 + flare * 80)));
        fillFadedFunnel(g2d, cx, floorY, twisterH, 3.5 * SCALE, 13.0 * SCALE, 4.0 * SCALE, 1.95, new Color(225, 255, 245, 175));

        for (int i = 0; i < 10; i++) {
            double normY = ((double) i / 10.0 + (animPhase * 0.075)) % 1.0;
            double y = floorY - normY * twisterH;
            double halfW = (10.0 + Math.pow(normY, 1.15) * 34.0) * SCALE;
            double sway = Math.sin(animPhase * 1.5 - normY * 5.2) * (6.5 * SCALE);
            int alpha = (int) (Math.sin(normY * Math.PI) * 215);
            if (alpha > 10) {
                g2d.setStroke(new BasicStroke((1.9f + flare) * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2d.setColor(i % 2 == 0 ? new Color(135, 255, 235, alpha) : new Color(245, 255, 250, alpha));
                g2d.drawArc((int) (cx + sway - halfW), (int) (y - 3.5 * SCALE), (int) (halfW * 2), (int) (7 * SCALE), 195, 150);
            }
        }

        g2d.setStroke(new BasicStroke(2.0f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        int chevW = scale(8);
        int chevH = scale(5);
        for (int c = 0; c < 3; c++) {
            double prog = ((c / 3.0) + (animPhase * 0.085)) % 1.0;
            int cy = (int) (floorY - scale(14) - prog * (twisterH * 0.78));
            int alpha = (int) (Math.sin(prog * Math.PI) * 225);
            g2d.setColor(new Color(235, 255, 245, Math.max(0, Math.min(255, alpha))));
            g2d.drawLine(cx - chevW, cy + chevH, cx, cy);
            g2d.drawLine(cx + chevW, cy + chevH, cx, cy);
        }
    }

    private void fillFadedFunnel(Graphics2D g2d, int cx, int floorY, double funnelH, double baseHalfW, double topHalfW, double swayAmp, double speedMult, Color baseColor) {
        int steps = 14;
        double[] leftX = new double[steps + 1];
        double[] rightX = new double[steps + 1];
        double[] ys = new double[steps + 1];

        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            ys[i] = floorY - t * funnelH;
            double flare = baseHalfW + Math.pow(t, 1.28) * (topHalfW - baseHalfW);
            double sway = Math.sin(animPhase * 1.35 * speedMult - t * 4.6) * swayAmp * (0.2 + 0.8 * t);
            leftX[i] = cx + sway - flare;
            rightX[i] = cx + sway + flare;
        }

        Path2D.Double poly = new Path2D.Double();
        poly.moveTo(leftX[0], ys[0]);
        for (int i = 1; i <= steps; i++) poly.lineTo(leftX[i], ys[i]);
        for (int i = steps; i >= 0; i--) poly.lineTo(rightX[i], ys[i]);
        poly.closePath();

        Color topTransparent = new Color(baseColor.getRed(), baseColor.getGreen(), baseColor.getBlue(), 0);
        Color midCol = new Color(baseColor.getRed(), baseColor.getGreen(), baseColor.getBlue(), (int) (baseColor.getAlpha() * 0.85));
        LinearGradientPaint grad = new LinearGradientPaint(
                0f, (float) (floorY - funnelH), 0f, (float) floorY,
                new float[]{0.0f, 0.35f, 1.0f},
                new Color[]{topTransparent, midCol, baseColor}
        );
        g2d.setPaint(grad);
        g2d.fill(poly);
    }

    private void renderTempestNovaCore(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        int nx = (int) (novaCenterX - xLevelOffset);
        int ny = (int) (novaCenterY - yLevelOffset);
        float chargeRatio = (float) Math.min(1.0, novaChargeTicks / MAX_CHARGE_TICKS);
        double pulse = 1.0 + 0.08 * Math.sin(animPhase * 2.2);
        int coreR = Math.max(12, (int) ((22.0 + chargeRatio * 34.0) * SCALE * pulse));

        Color midCol = chargeRatio > 0.72f ? new Color(255, 200, 75, 175) : new Color(65, 255, 160, 170);
        RadialGradientPaint novaPaint = new RadialGradientPaint(
                new Point2D.Float(nx, ny), coreR * 1.6f,
                new float[]{0.0f, 0.45f, 1.0f},
                new Color[]{new Color(245, 255, 235, 235), midCol, new Color(15, 120, 70, 0)}
        );
        g2d.setPaint(novaPaint);
        int outerD = (int) (coreR * 3.2);
        g2d.fillOval(nx - outerD / 2, ny - outerD / 2, outerD, outerD);

        int ringR = coreR + scale(8);
        g2d.setColor(new Color(20, 45, 40, 140));
        g2d.setStroke(new BasicStroke(2.6f * SCALE));
        g2d.drawOval(nx - ringR, ny - ringR, ringR * 2, ringR * 2);

        g2d.setColor(chargeRatio > 0.72f ? CRIMSON_WARN : GOLD_BRIGHT);
        g2d.drawArc(nx - ringR, ny - ringR, ringR * 2, ringR * 2, 90, -(int) (chargeRatio * 360));
    }

    private void renderPrismTethersAndCrystals(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        int nx = (int) (novaCenterX - xLevelOffset);
        int ny = (int) (novaCenterY - yLevelOffset);
        Player player = context.getPlayer();

        for (SpiritPrism p : prisms) {
            int px = (int) (p.worldX - xLevelOffset);
            int py = (int) (p.worldY - yLevelOffset + Math.sin(animPhase * 0.9 + p.phaseOffset) * (4.0 * SCALE));

            if (!p.alive) {
                if (p.shatterFlash > 0) {
                    float a = p.shatterFlash / 22.0f;
                    int r = scale(26 * (1.5f - a * 0.5f));
                    g2d.setColor(new Color(255, 225, 110, (int) (a * 210)));
                    g2d.setStroke(new BasicStroke(2.2f * SCALE));
                    g2d.drawOval(px - r, py - r, r * 2, r * 2);
                }
                continue;
            }

            g2d.setColor(new Color(80, 255, 165, 115));
            g2d.setStroke(new BasicStroke(3.2f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2d.drawLine(px, py, nx, ny);
            g2d.setColor(new Color(240, 255, 235, 210));
            g2d.setStroke(new BasicStroke(1.2f * SCALE));
            g2d.drawLine(px, py, nx, ny);

            boolean nearPlayer = (player != null) && Math.hypot(player.getHitBox().getCenterX() - p.worldX, player.getHitBox().getCenterY() - p.worldY) <= 2.6 * TILES_SIZE;
            int haloR = scale(nearPlayer ? 26 : 20);
            RadialGradientPaint glow = new RadialGradientPaint(
                    new Point2D.Float(px, py), haloR,
                    new float[]{0.0f, 0.55f, 1.0f},
                    new Color[]{Color.WHITE, nearPlayer ? GOLD_BRIGHT : EMERALD_BRIGHT, new Color(15, 120, 75, 0)}
            );
            g2d.setPaint(glow);
            g2d.fillOval(px - haloR, py - haloR, haloR * 2, haloR * 2);

            AffineTransform old = g2d.getTransform();
            g2d.translate(px, py);
            g2d.rotate(Math.sin(animPhase * 0.8 + p.phaseOffset) * 0.25);
            double cw = scale(10), ch = scale(18);
            Path2D.Double diamond = new Path2D.Double();
            diamond.moveTo(0, -ch);
            diamond.lineTo(cw, 0);
            diamond.lineTo(0, ch);
            diamond.lineTo(-cw, 0);
            diamond.closePath();

            g2d.setColor(nearPlayer ? GOLD_BRIGHT : EMERALD_BRIGHT);
            g2d.fill(diamond);
            g2d.setColor(Color.WHITE);
            g2d.scale(0.55, 0.55);
            g2d.fill(diamond);
            g2d.setTransform(old);
        }
    }

    private void renderNovaRays(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        int nx = (int) (novaCenterX - xLevelOffset);
        int ny = (int) (novaCenterY - yLevelOffset);
        double rayLen = 14.0 * TILES_SIZE;

        for (NovaRay ray : activeRays) {
            int ex = (int) (nx + Math.cos(ray.angleRad) * rayLen);
            int ey = (int) (ny + Math.sin(ray.angleRad) * rayLen);

            if (ray.tick < RAY_TELEGRAPH_TICKS) {
                float prog = (float) ray.tick / RAY_TELEGRAPH_TICKS;
                g2d.setColor(new Color(255, 85, 95, (int) (55 + 145 * prog)));
                g2d.setStroke(new BasicStroke((2.4f - prog * 1.2f) * SCALE));
                g2d.drawLine(nx, ny, ex, ey);
            }
            else if (ray.tick <= RAY_TELEGRAPH_TICKS + RAY_ACTIVE_TICKS) {
                g2d.setColor(new Color(80, 255, 165, 195));
                g2d.setStroke(new BasicStroke(7.0f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2d.drawLine(nx, ny, ex, ey);
                g2d.setColor(Color.WHITE);
                g2d.setStroke(new BasicStroke(2.4f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2d.drawLine(nx, ny, ex, ey);
            }
        }
    }

    private void renderObjectiveBanner(Graphics2D g2d) {
        int remaining = prisms.size() - shatteredCount;
        String text = "SHATTER THE SPIRIT SEALS! (" + shatteredCount + "/" + prisms.size() + ")";
        if (remaining <= 0) text = "TEMPEST NOVA BROKEN!";

        g2d.setFont(UIButtonRenderer.getFont(11.0f * SCALE));
        FontMetrics fm = g2d.getFontMetrics();
        int x = (GAME_WIDTH - fm.stringWidth(text)) / 2;
        int y = scale(48);
        g2d.setColor(new Color(0, 0, 0, 200));
        g2d.drawString(text, x + 1, y + 1);
        g2d.setColor(GOLD_BRIGHT);
        g2d.drawString(text, x, y);
    }

    @Override
    public boolean isActive() {
        return state != State.INACTIVE;
    }

    @Override
    public void reset() {
        if (roric != null) {
            roric.setInCombatSequence(false);
        }
        if (state != State.INACTIVE && context != null) {
            context.getLightManager().releaseAmbientDarkness();
        }
        this.state = State.INACTIVE;
        this.roric = null;
        this.prisms.clear();
        this.hurricane = null;
        this.activeRays.clear();
        this.novaChargeTicks = 0;
        this.rayHitGraceTicks = 0;
        this.twisterLaunchCooldown = 0;
        this.launchGlideTicks = 0;
        this.shatteredCount = 0;
    }
}