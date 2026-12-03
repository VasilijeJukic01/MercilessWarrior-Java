package platformer.gameplay.combat.types;

import platformer.engine.animation.Anim;
import platformer.engine.audio.Audio;
import platformer.engine.audio.types.Sound;
import platformer.engine.controller.KeyboardController;
import platformer.engine.core.Framework;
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
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import static platformer.shared.constants.Constants.*;

/**
 * Tempest Gale Tether minigame for Phases 1 & 2 of the Roric boss fight.
 * The player fights against an emerald headwind, jumps low gale-blades, slashes golden cores to surge forward, and shatters Roric's tether.
 */
public class RoricGaleTether implements CombatSequence {

    private enum State {
        INACTIVE,
        INTRO,
        TUG_OF_WAR,
        FINISHER
    }

    private enum WaveType {
        LOW_EMERALD_BLADE,
        MID_GOLDEN_CORE
    }

    private static class GaleWave {
        final WaveType type;
        double x, y;
        final double vx;
        final Rectangle2D.Double hitBox;
        double spinAngle = 0.0;

        GaleWave(WaveType type, double x, double y, double vx, double w, double h) {
            this.type = type;
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.hitBox = new Rectangle2D.Double(x - w * 0.5, y - h * 0.5, w, h);
        }

        void update() {
            x += vx;
            spinAngle += 0.16;
            hitBox.x = x - hitBox.width * 0.5;
            hitBox.y = y - hitBox.height * 0.5;
        }
    }

    private static final int INTRO_TICKS = 34;
    private static final int MAX_TUG_TICKS = 1500;
    private static final int FINISHER_TICKS = 26;
    private static final int MAX_TOTAL_TICKS = 1600;
    private static final long MIN_PHASE_RUNWAY_MS = 4000L;

    private static final Color EMERALD_BRIGHT = new Color(90, 255, 165);
    private static final Color GOLD_BRIGHT = new Color(255, 215, 65);

    private GameContext context;
    private State state = State.INACTIVE;
    private Roric roric;
    private int stateTick = 0;
    private int totalActiveTicks = 0;

    private double arenaFloorY;
    private double pStartX, pStartY, pAnchorX, pAnchorY;

    private int roricSide = 1;
    private double roricAnchorX;
    private double hazardWallX;
    private double breakZoneRadius;
    private double surgeBoostVx = 0.0;
    private int hazardHitCooldown = 0;
    private int spawnTimer = 0;
    private int waveCount = 0;
    private double vortexAngle = 0.0;
    private final List<GaleWave> activeWaves = new ArrayList<>();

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
        if (!hasSafeMusicalRunway(targetRoric)) return false;

        player.removeActions(PlayerAction.DASH, PlayerAction.DASH_HIT);

        this.roric = targetRoric;
        this.totalActiveTicks = 0;
        this.state = State.INTRO;
        this.stateTick = 0;
        this.surgeBoostVx = 0.0;
        this.hazardHitCooldown = 0;
        this.spawnTimer = 30;
        this.waveCount = 0;
        this.activeWaves.clear();

        int[][] lvlData = context.getLevelManager().getCurrentLevel().getLvlData();
        double arenaW = lvlData.length * TILES_SIZE;
        this.arenaFloorY = CollisionDetector.getGroundY(arenaW * 0.5, Math.min(player.getHitBox().y, 5.0 * TILES_SIZE), lvlData);

        this.roricSide = (player.getHitBox().getCenterX() <= arenaW * 0.52) ? 1 : -1;
        if (roricSide == 1) {
            this.roricAnchorX = (lvlData.length - 4.2) * TILES_SIZE;
            this.hazardWallX = 2.2 * TILES_SIZE;
        }
        else {
            this.roricAnchorX = 3.8 * TILES_SIZE;
            this.hazardWallX = (lvlData.length - 2.2) * TILES_SIZE;
        }
        this.breakZoneRadius = 3.6 * TILES_SIZE;

        double startPlayerX = roricAnchorX - (roricSide * 10.5 * TILES_SIZE);
        startPlayerX = Math.max(5.5 * TILES_SIZE, Math.min((lvlData.length - 6.5) * TILES_SIZE, startPlayerX));
        player.getHitBox().x = startPlayerX;
        player.getHitBox().y = arenaFloorY - player.getHitBox().height - 1;
        player.setInAir(false);
        player.setAirSpeed(0);
        player.setFacingDirection(roricSide);

        Direction roricFace = (roricSide == 1) ? Direction.LEFT : Direction.RIGHT;
        roric.setInCombatSequence(true);
        roric.getAttackHandler().interruptAndIdle();
        roric.setVisible(true);
        roric.getHitBox().x = roricAnchorX - (roric.getHitBox().width * 0.5);
        roric.getHitBox().y = arenaFloorY - roric.getHitBox().height - 1;
        roric.setInAir(false);
        roric.setAirSpeed(0);
        roric.setXSpeed(0);
        roric.setCinematicPose(Anim.ATTACK_2, 7, roricFace, false);

        context.getProjectileManager().reset();
        context.getSpellManager().reset();
        context.getLightManager().overrideAmbientDarkness(175);
        context.getRainManager().setStormIntensity(2.85);
        context.getScreenEffectsManager().triggerShake(14, 8.5);
        context.getScreenEffectsManager().triggerLightningStrobe(EMERALD_BRIGHT, 135, false);

        Audio.getInstance().getAudioPlayer().playSound(Sound.ANITA_WIND_SPELL);
        return true;
    }

    private boolean hasSafeMusicalRunway(Roric targetRoric) {
        RoricPhaseManager.RoricPhase phase = targetRoric.getPhaseManager().getCurrentPhase();
        if (phase != RoricPhaseManager.RoricPhase.INTRO && phase != RoricPhaseManager.RoricPhase.ASSAULT) {
            return false;
        }
        long elapsed = targetRoric.getPhaseManager().getFightElapsedMs();
        long[] boundaries = {92750L, 162000L};
        for (long b : boundaries) {
            if (elapsed < b && (b - elapsed) < MIN_PHASE_RUNWAY_MS) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean allowsPlayerFreeMovement() {
        return state == State.INTRO || state == State.TUG_OF_WAR;
    }

    @Override
    public boolean onAttackInput() {
        if (state != State.TUG_OF_WAR) return false;
        Player player = context.getPlayer();
        if (isPlayerInBreakZone()) {
            startFinisher();
            return true;
        }
        if (player != null) {
            player.setFacingDirection(roricSide);
            player.performAttack();
            trySlashNearbyGoldenCore(player);
        }
        return true;
    }

    private void trySlashNearbyGoldenCore(Player player) {
        double px = player.getHitBox().getCenterX(), py = player.getHitBox().getCenterY();
        double reachX = 2.6 * TILES_SIZE, reachY = 2.2 * TILES_SIZE;

        Iterator<GaleWave> it = activeWaves.iterator();
        while (it.hasNext()) {
            GaleWave w = it.next();
            if (w.type == WaveType.MID_GOLDEN_CORE && Math.abs(w.x - px) <= reachX && Math.abs(w.y - py) <= reachY) {
                onGoldenCoreSlashed(player, w);
                it.remove();
                return;
            }
        }
    }

    @Override
    public void update() {
        if (state == State.INACTIVE) return;

        Player player = context.getPlayer();
        if (player == null || player.getCurrentHealth() <= 0 || roric == null || !roric.isAlive()) {
            reset();
            return;
        }

        totalActiveTicks++;
        if (totalActiveTicks > MAX_TOTAL_TICKS) {
            finishTether(player, true);
            return;
        }

        try {
            roric.getPhaseManager().update();
            if (roric.getPhaseManager().getCurrentPhase() == RoricPhaseManager.RoricPhase.BRIDGE || roric.getPhaseManager().getCurrentPhase() == RoricPhaseManager.RoricPhase.VICTORY) {
                finishTether(player, false);
                return;
            }

            vortexAngle += 0.14;
            if (hazardHitCooldown > 0) hazardHitCooldown--;
            Direction roricFace = (roricSide == 1) ? Direction.LEFT : Direction.RIGHT;

            switch (state) {
                case INTRO -> {
                    stateTick++;
                    roric.setCinematicPose(Anim.ATTACK_2, 7, roricFace, false);
                    if (stateTick >= INTRO_TICKS) {
                        state = State.TUG_OF_WAR;
                        stateTick = 0;
                        Audio.getInstance().getAudioPlayer().playSound(Sound.ARROW);
                    }
                }
                case TUG_OF_WAR -> updateTugOfWar(player, roricFace);
                case FINISHER -> updateFinisher(player, roricFace);
                default -> {}
            }
            context.getCamera().update(player);
        } catch (Exception e) {
            Logger.getInstance().notify("RoricGaleTether error: " + e.getMessage(), Message.ERROR);
            reset();
        }
    }

    private void updateTugOfWar(Player player, Direction roricFace) {
        stateTick++;

        boolean isPhase2 = (roric.getPhaseManager().getCurrentPhase() == RoricPhaseManager.RoricPhase.ASSAULT);
        double basePull = (isPhase2 ? 0.92 : 0.82) * SCALE;

        Rectangle2D.Double pBox = player.getHitBox();
        double distToHazard = Math.abs(pBox.getCenterX() - hazardWallX);
        double suctionBonus = Math.max(0.0, 1.0 - (distToHazard / (9.0 * TILES_SIZE))) * (0.28 * SCALE);
        double windPushSpeed = basePull + suctionBonus;

        if (player.checkAction(PlayerAction.DASH) || Math.abs(surgeBoostVx) > 0.45 * SCALE) {
            windPushSpeed = 0.0;
        }
        else if (player.isInAir()) windPushSpeed *= 0.72;

        double netPushX = (-roricSide * windPushSpeed) + surgeBoostVx;
        surgeBoostVx *= 0.89;
        if (Math.abs(surgeBoostVx) < 0.08) surgeBoostVx = 0.0;

        int[][] lvlData = context.getLevelManager().getCurrentLevel().getLvlData();
        if (CollisionDetector.canMoveHere(pBox.x + netPushX, pBox.y, pBox.width, pBox.height, lvlData)) {
            pBox.x += netPushX;
        }

        if (isPlayerInBreakZone() && (player.checkAction(PlayerAction.DASH) || player.checkAction(PlayerAction.ATTACK) || Math.abs(surgeBoostVx) > 0.5 * SCALE)) {
            startFinisher();
            return;
        }

        if (distToHazard <= 1.55 * TILES_SIZE && hazardHitCooldown == 0) {
            hazardHitCooldown = 55;
            Audio.getInstance().getAudioPlayer().playHitSound();
            context.getScreenEffectsManager().triggerShake(14, 9.0);
            context.getScreenEffectsManager().triggerLightningStrobe(EMERALD_BRIGHT, 135, false);
            if (player.getCurrentHealth() > 10) {
                player.applyStatusDamage(-7.0);
            }
            this.surgeBoostVx = roricSide * (4.4 * SCALE);
            context.getEffectManager().spawnDustParticles(pBox.getCenterX(), pBox.getCenterY(), 18, DustType.RORIC_TELEPORT_IN, roricSide, player);
        }

        int cycleLength = isPhase2 ? 98 : 112;
        spawnTimer--;
        int elapsedInCycle = cycleLength - Math.max(0, spawnTimer);
        int bowFrame;
        if (elapsedInCycle < 50) bowFrame = 3 + (elapsedInCycle * 5) / 50;
        else if (elapsedInCycle < 70) bowFrame = (stateTick / 6) % 2 == 0 ? 7 : 8;
        else bowFrame = Math.min(13, 9 + ((elapsedInCycle - 70) * 5) / Math.max(1, cycleLength - 70));
        roric.setCinematicPose(Anim.ATTACK_2, bowFrame, roricFace, false);

        if (spawnTimer <= 0) {
            spawnGaleObstacle(isPhase2);
            roric.setCinematicPose(Anim.ATTACK_2, 9, roricFace, false);
            spawnTimer = cycleLength;
        }

        updateGaleWaves(player);
        if (stateTick >= MAX_TUG_TICKS) {
            finishTether(player, true);
        }
    }

    private void spawnGaleObstacle(boolean isPhase2) {
        double spawnX = roricAnchorX - (roricSide * 1.2 * TILES_SIZE);
        double speed = (isPhase2 ? 1.95 : 1.75) * SCALE;
        double vx = -roricSide * speed;

        WaveType type = (waveCount % 2 == 0) ? WaveType.MID_GOLDEN_CORE : WaveType.LOW_EMERALD_BLADE;
        waveCount++;

        Audio.getInstance().getAudioPlayer().playSound(Sound.ARROW);
        if (type == WaveType.LOW_EMERALD_BLADE) {
            activeWaves.add(new GaleWave(type, spawnX, arenaFloorY - (13 * SCALE), vx, 20 * SCALE, 20 * SCALE));
        }
        else {
            activeWaves.add(new GaleWave(type, spawnX, arenaFloorY - (28 * SCALE), vx * 0.88, 28 * SCALE, 28 * SCALE));
        }
    }

    private void updateGaleWaves(Player player) {
        Rectangle2D.Double pBox = player.getHitBox();
        boolean playerSlashing = player.checkAction(PlayerAction.ATTACK) || player.checkAction(PlayerAction.DASH);

        Iterator<GaleWave> it = activeWaves.iterator();
        while (it.hasNext()) {
            GaleWave w = it.next();
            w.update();

            if ((roricSide == 1 && w.x < hazardWallX - TILES_SIZE) || (roricSide == -1 && w.x > hazardWallX + TILES_SIZE)) {
                it.remove();
                continue;
            }

            if (w.type == WaveType.MID_GOLDEN_CORE && playerSlashing) {
                if (Math.abs(w.x - pBox.getCenterX()) <= 2.4 * TILES_SIZE && Math.abs(w.y - pBox.getCenterY()) <= 2.0 * TILES_SIZE) {
                    onGoldenCoreSlashed(player, w);
                    it.remove();
                    continue;
                }
            }

            if (w.hitBox.intersects(pBox)) {
                if (w.type == WaveType.MID_GOLDEN_CORE) {
                    context.getEffectManager().spawnDustParticles(w.x, w.y, 6, DustType.IMPACT_SPARK, 0, null);
                    it.remove();
                    continue;
                }

                if (player.checkAction(PlayerAction.DASH)) continue;

                Audio.getInstance().getAudioPlayer().playHitSound();
                context.getScreenEffectsManager().triggerShake(8, 5.0);
                player.applyStatusDamage(-6.0);
                this.surgeBoostVx = -roricSide * (1.8 * SCALE);
                context.getEffectManager().spawnDustParticles(w.x, w.y, 12, DustType.PLAYER_HIT, -roricSide, player);
                it.remove();
            }
        }
    }

    private void onGoldenCoreSlashed(Player player, GaleWave core) {
        Audio.getInstance().getAudioPlayer().playBlockSound("Player");
        EventBus.getInstance().publish(new HitStopEvent(6));

        int sx = (int) core.x - context.getCamera().getXOffset();
        int sy = (int) core.y - context.getCamera().getYOffset();
        context.getScreenEffectsManager().triggerShockwave(sx, sy, scale(75), 16, GOLD_BRIGHT);
        context.getScreenEffectsManager().triggerLightningStrobe(GOLD_BRIGHT, 110, false);
        context.getEffectManager().spawnDustParticles(core.x, core.y, 18, DustType.CRITICAL_HIT, roricSide, null);

        this.surgeBoostVx = roricSide * (5.8 * SCALE);
        player.recordUltimateAfterimage();
        player.getCooldown()[Cooldown.DASH.ordinal()] = 0;
        player.changeStamina(15.0);
        context.getEffectManager().spawnDamageNumber("GALE SURGE!", core.x, player.getHitBox().y - 10 * SCALE, GOLD_BRIGHT);
    }

    private boolean isPlayerInBreakZone() {
        Player player = context.getPlayer();
        if (player == null || roric == null) return false;
        return Math.abs(player.getHitBox().getCenterX() - roricAnchorX) <= breakZoneRadius;
    }

    private void startFinisher() {
        Player player = context.getPlayer();
        this.state = State.FINISHER;
        this.stateTick = 0;
        this.activeWaves.clear();

        this.pStartX = player.getHitBox().x;
        this.pStartY = player.getHitBox().y;
        this.pAnchorX = roricAnchorX - (roricSide * 1.1 * TILES_SIZE) - (player.getHitBox().width * 0.5);
        this.pAnchorY = arenaFloorY - player.getHitBox().height - 1;

        player.setFacingDirection(roricSide);
        player.setUltimateAnimation(Anim.AIR_ATTACK, 2);
        Audio.getInstance().getAudioPlayer().playSound(Sound.DASH);
        Audio.getInstance().getAudioPlayer().playSlashSound();
    }

    private void updateFinisher(Player player, Direction roricFace) {
        stateTick++;
        double t = Math.min(1.0, (double) stateTick / FINISHER_TICKS);
        double eased = 1.0 - Math.pow(1.0 - t, 3);

        player.getHitBox().x = pStartX + (pAnchorX - pStartX) * eased;
        player.getHitBox().y = pStartY + (pAnchorY - pStartY) * eased;
        player.recordUltimateAfterimage();

        if (stateTick == 12) {
            roric.getAudioHandler().playNovaShatter();
            Audio.getInstance().getAudioPlayer().playBlockSound("Player");
            EventBus.getInstance().publish(new HitStopEvent(12));
            context.getScreenEffectsManager().triggerShake(24, 13.5);
            context.getScreenEffectsManager().triggerLightningStrobe(GOLD_BRIGHT, 195, true);

            int sx = (int) roric.getHitBox().getCenterX() - context.getCamera().getXOffset();
            int sy = (int) roric.getHitBox().getCenterY() - context.getCamera().getYOffset();
            context.getScreenEffectsManager().triggerShockwave(sx, sy, scale(170), 26, GOLD_BRIGHT);
            context.getScreenEffectsManager().triggerShockwave(sx, sy, scale(105), 18, EMERALD_BRIGHT);
            context.getEffectManager().spawnDustParticles(roric.getHitBox().getCenterX(), roric.getHitBox().getCenterY(), 28, DustType.CRITICAL_HIT, roricSide, null);
            context.getEffectManager().spawnDamageNumber("TETHER SHATTERED!", roric.getHitBox().getCenterX(), roric.getHitBox().y - 12 * SCALE, GOLD_BRIGHT);

            roric.setCinematicPose(Anim.JUMP_FALL, 11, roricFace, false);
            player.changeHealth(20.0);
            player.changeStamina(35.0);
            player.getUltimateHandler().addCharge(25.0);
        }

        if (stateTick >= FINISHER_TICKS) finishTether(player, true);
    }

    private void finishTether(Player player, boolean grantGraceCooldown) {
        player.getHitBox().y = arenaFloorY - player.getHitBox().height - 1;
        player.setInAir(false);
        player.setAirSpeed(0);
        player.setUltimateAnimation(Anim.IDLE, 0);

        if (roric != null) {
            roric.setInCombatSequence(false);
            roric.getHitBox().y = arenaFloorY - roric.getHitBox().height - 1;
            roric.setInAir(false);
            roric.setAirSpeed(0);
            roric.setXSpeed(0);
            roric.setState(RoricState.IDLE);
            roric.setEnemyAction(Anim.IDLE);
            roric.setAttackCooldown(grantGraceCooldown ? 5.0 : 3.0);
        }

        context.getScreenEffectsManager().setLetterboxActive(false);
        if (roric == null || roric.getPhaseManager().getCurrentPhase() != RoricPhaseManager.RoricPhase.BRIDGE) {
            context.getLightManager().overrideAmbientDarkness(130);
        }

        this.state = State.INACTIVE;
        this.roric = null;
        this.activeWaves.clear();
        this.surgeBoostVx = 0;
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (state == State.INACTIVE || roric == null) return;

        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        renderBriarVortexWall(g2d, xLevelOffset, yLevelOffset);
        renderSpiritTetherChain(g2d, xLevelOffset, yLevelOffset);
        renderBreakZoneRing(g2d, xLevelOffset, yLevelOffset);
        renderGaleWaves(g2d, xLevelOffset, yLevelOffset);
        renderTetherPrompts(g2d, xLevelOffset, yLevelOffset);

        g2d.dispose();
    }

    private void renderBriarVortexWall(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        int vx = (int) (hazardWallX - xLevelOffset);
        int floorY = (int) (arenaFloorY - yLevelOffset);
        int tornadoH = Math.max(floorY + scale(20), scale(340));
        int auraW = scale(180);
        RadialGradientPaint stormAura = new RadialGradientPaint(
                new Point2D.Float(vx, floorY - tornadoH * 0.42f), auraW,
                new float[]{0.0f, 0.45f, 1.0f},
                new Color[]{new Color(4, 26, 22, 225), new Color(16, 95, 72, 130), new Color(0, 0, 0, 0)}
        );
        g2d.setPaint(stormAura);
        g2d.fillOval(vx - auraW, (int) (floorY - tornadoH * 0.42f - auraW), auraW * 2, auraW * 2);

        fillVolumetricFunnel(g2d, vx, floorY, tornadoH, 34.0 * SCALE, 108.0 * SCALE, 10.0 * SCALE, 1.0, new Color(8, 36, 30, 210));
        fillVolumetricFunnel(g2d, vx, floorY, tornadoH, 24.0 * SCALE, 76.0 * SCALE, 13.0 * SCALE, 1.35, new Color(20, 110, 82, 175));
        fillVolumetricFunnel(g2d, vx, floorY, tornadoH, 13.0 * SCALE, 44.0 * SCALE, 9.0 * SCALE, 1.75, new Color(75, 225, 155, 145));
        fillVolumetricFunnel(g2d, vx, floorY, tornadoH, 5.5 * SCALE, 18.0 * SCALE, 6.0 * SCALE, 2.10, new Color(215, 255, 235, 165));

        int shears = 14;
        for (int i = 0; i < shears; i++) {
            double normY = ((double) i / shears + (vortexAngle * 0.045)) % 1.0;
            double y = floorY - normY * tornadoH;
            double halfW = (24.0 + Math.pow(normY, 1.25) * 72.0) * SCALE;
            double sway = Math.sin(vortexAngle * 1.9 - normY * 5.2) * (11.0 * SCALE);
            double cx = vx + sway;
            Path2D.Double band = new Path2D.Double();
            double tilt = 9.0 * SCALE;
            double thickness = (3.5 + normY * 3.5) * SCALE;
            band.moveTo(cx - halfW * 0.92, y + tilt * 0.4);
            band.quadTo(cx, y - tilt, cx + halfW * 0.92, y - tilt * 0.35);
            band.quadTo(cx, y - tilt + thickness, cx - halfW * 0.92, y + tilt * 0.4);
            band.closePath();

            int alpha = (int) (Math.sin(normY * Math.PI) * 190);
            if (alpha > 8) {
                g2d.setColor((i % 2 == 0) ? new Color(120, 255, 190, alpha) : new Color(230, 255, 240, Math.min(255, alpha)));
                g2d.fill(band);
            }
        }

        if ((stateTick / 4) % 3 == 0) {
            Path2D.Double bolt = new Path2D.Double();
            int segs = 12;
            for (int k = 0; k <= segs; k++) {
                double t = (double) k / segs;
                double by = floorY - t * tornadoH;
                double j1 = Math.sin(vortexAngle * 8.5 + k * 2.7);
                double j2 = Math.cos(vortexAngle * 5.3 - k * 4.9);
                double jitter = (k == 0 || k == segs) ? 0 : ((j1 * 0.65 + j2 * 0.35) * (16.0 + t * 20.0) * SCALE);
                double bx = vx + jitter;
                if (k == 0) bolt.moveTo(bx, by);
                else bolt.lineTo(bx, by);
            }
            g2d.setColor(new Color(110, 255, 185, 155));
            g2d.setStroke(new BasicStroke(2.8f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2d.draw(bolt);
            g2d.setColor(new Color(245, 255, 250, 230));
            g2d.setStroke(new BasicStroke(1.1f * SCALE));
            g2d.draw(bolt);
        }

        Shape oldClip = g2d.getClip();
        g2d.clipRect(0, 0, GAME_WIDTH, floorY + scale(2));

        int crestR = scale(52);
        RadialGradientPaint groundGlow = new RadialGradientPaint(
                new Point2D.Float(vx, floorY), crestR,
                new float[]{0.0f, 0.45f, 1.0f},
                new Color[]{new Color(145, 255, 200, 145), new Color(25, 130, 95, 70), new Color(10, 40, 32, 0)}
        );
        g2d.setPaint(groundGlow);
        g2d.fillOval(vx - crestR, floorY - crestR, crestR * 2, crestR * 2);

        for (int p = 0; p < 6; p++) {
            double side = (p % 2 == 0) ? -1.0 : 1.0;
            double cycle = ((p / 6.0) + (vortexAngle * 0.16)) % 1.0;
            double px = vx + side * (10.0 + cycle * 38.0) * SCALE;
            double py = floorY - Math.sin(cycle * Math.PI) * (12.0 * SCALE);
            int puffR = Math.max(4, (int) ((14.0 - cycle * 8.0) * SCALE));
            int alpha = (int) (Math.sin(cycle * Math.PI) * 125);
            if (alpha > 6) {
                RadialGradientPaint wisp = new RadialGradientPaint(
                        new Point2D.Float((float) px, (float) py), puffR,
                        new float[]{0.0f, 1.0f},
                        new Color[]{new Color(130, 255, 195, alpha), new Color(20, 110, 80, 0)}
                );
                g2d.setPaint(wisp);
                g2d.fillOval((int) (px - puffR), (int) (py - puffR), puffR * 2, puffR * 2);
            }
        }
        g2d.setClip(oldClip);
        g2d.setStroke(new BasicStroke(1.6f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int w = 0; w < 9; w++) {
            double progress = ((w / 9.0) + (vortexAngle * 0.14)) % 1.0;
            double distFromVortex = (1.0 - progress) * (240.0 * SCALE);
            double sx = vx + (roricSide * distFromVortex);
            double sy = floorY - scale(14 + (w * 24) % 160) + Math.sin(progress * Math.PI * 2.0 + w) * scale(8);
            double streakLen = (26.0 + progress * 24.0) * SCALE;
            int alpha = (int) (Math.sin(progress * Math.PI) * 165);
            if (alpha > 10) {
                g2d.setColor(new Color(145, 255, 205, alpha));
                g2d.drawLine((int) sx, (int) sy, (int) (sx + roricSide * streakLen), (int) sy);
            }
        }
    }

    private void fillVolumetricFunnel(Graphics2D g2d, int vx, int floorY, int tornadoH, double baseHalfW, double topHalfW, double swayAmp, double speedMult, Color color) {
        int steps = 18;
        double[] leftX = new double[steps + 1];
        double[] rightX = new double[steps + 1];
        double[] ys = new double[steps + 1];

        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            ys[i] = floorY - t * tornadoH;
            double flare = baseHalfW + Math.pow(t, 1.32) * (topHalfW - baseHalfW);
            double edgeWave = Math.sin(vortexAngle * 2.1 * speedMult - t * 6.5) * (4.5 * SCALE);
            double centerSway = Math.sin(vortexAngle * 1.5 * speedMult - t * 4.2) * swayAmp * (0.25 + 0.75 * t);
            leftX[i] = vx + centerSway - flare - edgeWave;
            rightX[i] = vx + centerSway + flare - edgeWave * 0.6;
        }

        Path2D.Double poly = new Path2D.Double();
        poly.moveTo(leftX[0], ys[0]);
        for (int i = 1; i <= steps; i++) {
            poly.lineTo(leftX[i], ys[i]);
        }
        for (int i = steps; i >= 0; i--) {
            poly.lineTo(rightX[i], ys[i]);
        }
        poly.closePath();

        g2d.setColor(color);
        g2d.fill(poly);
    }

    private void renderSpiritTetherChain(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        Player player = context.getPlayer();
        if (player == null) return;

        double px = player.getHitBox().getCenterX() - xLevelOffset;
        double py = player.getHitBox().getCenterY() - yLevelOffset;
        double rx = roric.getHitBox().getCenterX() - xLevelOffset;
        double ry = roric.getHitBox().getCenterY() - yLevelOffset;

        boolean inZone = isPlayerInBreakZone();
        Color chainCol = inZone ? GOLD_BRIGHT : EMERALD_BRIGHT;

        Path2D.Double waveChain = new Path2D.Double();
        waveChain.moveTo(px, py);
        int segments = 18;
        for (int i = 1; i <= segments; i++) {
            double t = (double) i / segments;
            double cx = px + (rx - px) * t;
            double cy = py + (ry - py) * t + Math.sin(t * Math.PI * 5.0 - vortexAngle * 2.5) * (4.5 * SCALE * Math.sin(t * Math.PI));
            waveChain.lineTo(cx, cy);
        }

        g2d.setColor(new Color(chainCol.getRed(), chainCol.getGreen(), chainCol.getBlue(), 130));
        g2d.setStroke(new BasicStroke(3.2f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2d.draw(waveChain);

        g2d.setColor(new Color(255, 255, 240, 220));
        g2d.setStroke(new BasicStroke(1.2f * SCALE));
        g2d.draw(waveChain);
    }

    private void renderBreakZoneRing(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        int rx = (int) (roricAnchorX - xLevelOffset);
        int floorY = (int) (arenaFloorY - yLevelOffset);
        int rad = (int) breakZoneRadius;
        boolean inZone = isPlayerInBreakZone();

        Color zoneCol = inZone ? GOLD_BRIGHT : EMERALD_BRIGHT;
        int alpha = inZone ? 190 : 95;

        g2d.setColor(new Color(zoneCol.getRed(), zoneCol.getGreen(), zoneCol.getBlue(), alpha));
        g2d.setStroke(new BasicStroke((inZone ? 2.6f : 1.5f) * SCALE));
        g2d.drawArc(rx - rad, floorY - scale(36), rad * 2, scale(72), 0, 180);

        g2d.setColor(new Color(zoneCol.getRed(), zoneCol.getGreen(), zoneCol.getBlue(), alpha / 3));
        g2d.fillRect(rx - rad, floorY - scale(4), rad * 2, scale(4));
    }

    private void renderGaleWaves(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        Player player = context.getPlayer();
        double px = (player != null) ? player.getHitBox().getCenterX() : 0;
        String attackKey = Framework.getInstance().getKeyboardController().getKeyName("Attack").toUpperCase();

        for (GaleWave w : activeWaves) {
            int sx = (int) (w.x - xLevelOffset);
            int sy = (int) (w.y - yLevelOffset);

            if (w.type == WaveType.MID_GOLDEN_CORE) {
                boolean inSlashRange = (player != null) && Math.abs(w.x - px) <= 2.6 * TILES_SIZE;
                int r = scale(inSlashRange ? 18 : 15);
                RadialGradientPaint glow = new RadialGradientPaint(
                        new Point2D.Float(sx, sy), r,
                        new float[]{0.0f, 0.55f, 1.0f},
                        new Color[]{Color.WHITE, GOLD_BRIGHT, new Color(255, 160, 0, 0)}
                );
                g2d.setPaint(glow);
                g2d.fillOval(sx - r, sy - r, r * 2, r * 2);

                if (inSlashRange) {
                    int ringR = scale(21);
                    g2d.setColor(Color.WHITE);
                    g2d.setStroke(new BasicStroke(2.0f * SCALE));
                    g2d.drawOval(sx - ringR, sy - ringR, ringR * 2, ringR * 2);
                }

                AffineTransform old = g2d.getTransform();
                g2d.translate(sx, sy);
                g2d.rotate(w.spinAngle);
                Path2D.Double star = buildFourPointStar(scale(inSlashRange ? 20 : 16), scale(4));
                g2d.setColor(inSlashRange ? Color.WHITE : GOLD_BRIGHT);
                g2d.fill(star);
                g2d.setTransform(old);

                g2d.setFont(UIButtonRenderer.getFont((inSlashRange ? 11.0f : 9.5f) * SCALE));
                g2d.setColor(inSlashRange ? Color.WHITE : GOLD_BRIGHT);
                g2d.drawString("[" + attackKey + "] BOOST!", sx - scale(24), sy - scale(18));
            }
            else {
                AffineTransform old = g2d.getTransform();
                g2d.translate(sx, sy);
                double dirSign = Math.signum(w.vx);
                int bw = scale(18);
                int bh = scale(24);

                Path2D.Double crescent = new Path2D.Double();
                crescent.moveTo(-dirSign * bw * 0.4, -bh * 0.5);
                crescent.quadTo(dirSign * bw * 0.8, 0, -dirSign * bw * 0.4, bh * 0.5);
                crescent.quadTo(dirSign * bw * 0.15, 0, -dirSign * bw * 0.4, -bh * 0.5);
                crescent.closePath();

                g2d.setColor(EMERALD_BRIGHT);
                g2d.fill(crescent);
                g2d.setColor(Color.WHITE);
                g2d.scale(0.65, 0.65);
                g2d.fill(crescent);
                g2d.setTransform(old);

                g2d.setFont(UIButtonRenderer.getFont(8.5f * SCALE));
                g2d.setColor(EMERALD_BRIGHT);
                g2d.drawString("JUMP!", sx - scale(14), sy - scale(16));
            }
        }
    }

    private void renderTetherPrompts(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        if (!isPlayerInBreakZone() || state != State.TUG_OF_WAR) return;
        KeyboardController kc = Framework.getInstance().getKeyboardController();
        String attackKey = kc.getKeyName("Attack").toUpperCase();

        Player player = context.getPlayer();
        String prompt = "[" + attackKey + "] SHATTER THE GALE!";
        g2d.setFont(UIButtonRenderer.getFont(13.0f * SCALE));
        FontMetrics pfm = g2d.getFontMetrics();
        int px = (int) (player.getHitBox().getCenterX() - xLevelOffset) - pfm.stringWidth(prompt) / 2;
        int py = (int) (player.getHitBox().y - yLevelOffset - 22 * SCALE);

        g2d.setColor(new Color(0, 0, 0, 230));
        g2d.drawString(prompt, px + 1, py + 1);
        g2d.setColor(GOLD_BRIGHT);
        g2d.drawString(prompt, px, py);
    }

    private Path2D.Double buildFourPointStar(double outerR, double innerR) {
        Path2D.Double star = new Path2D.Double();
        for (int i = 0; i < 8; i++) {
            double a = i * (Math.PI / 4.0);
            double r = (i % 2 == 0) ? outerR : innerR;
            double px = Math.cos(a) * r;
            double py = Math.sin(a) * r;
            if (i == 0) star.moveTo(px, py);
            else star.lineTo(px, py);
        }
        star.closePath();
        return star;
    }

    @Override
    public boolean disablesPlayerDash() {
        return state == State.INTRO || state == State.TUG_OF_WAR;
    }

    @Override
    public boolean isActive() {
        return state != State.INACTIVE;
    }

    @Override
    public void reset() {
        if (state != State.INACTIVE && context != null) {
            context.getScreenEffectsManager().setLetterboxActive(false);
            context.getLightManager().releaseAmbientDarkness();
        }
        if (roric != null) roric.setInCombatSequence(false);
        this.state = State.INACTIVE;
        this.roric = null;
        this.totalActiveTicks = 0;
        this.surgeBoostVx = 0;
        this.activeWaves.clear();
    }
}