package platformer.world.gameObjects.objects;

import platformer.engine.audio.Audio;
import platformer.engine.audio.types.Sound;
import platformer.engine.core.GameContext;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.effects.ScreenShakeEvent;
import platformer.vfx.effects.particles.DustType;
import platformer.gameplay.entities.player.Player;
import platformer.world.gameObjects.GameObject;
import platformer.world.gameObjects.ObjType;
import platformer.gameplay.projectiles.Projectile;
import platformer.gameplay.projectiles.types.Fireball;
import platformer.engine.physics.CollisionDetector;

import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;

import static platformer.shared.constants.Constants.*;

/**
 * Reusable fire-ignitable puzzle brazier with end-only sequence verification (zero early leaks), optional decoy braziers (puzzleOrder <= 0),
 * night-only activation, trap punishment on failed sequence, and permanent world-flag completion.
 */
public class PuzzleBrazier extends GameObject {

    private static final int DRAW_WID = scale(52);
    private static final int DRAW_HEI = scale(52);
    private static final int HB_WID = scale(36);
    private static final int HB_HEI = scale(52);

    private static final int FLAME_COUNT = 5;
    private static final double WRONG_ORDER_DAMAGE = 20.0;
    private static final int VERDICT_DELAY_TICKS = 30;

    private final String puzzleId;
    private final int puzzleOrder;
    private final boolean requireNight;
    private final String rewardFlag;

    private GameContext context;
    private BufferedImage trimmedSprite;
    private boolean lit = false;
    private boolean solved = false;
    private int litStep = 0;
    private int pendingVerdictTicks = 0;
    private boolean pendingVerdictSuccess = false;
    private int cooldownTicks = 0;
    private int sparkTick = 0;
    private double flameTime = 0.0;

    private final double[] tongueOffsetX = new double[FLAME_COUNT];
    private final double[] tonguePhase = new double[FLAME_COUNT];
    private final double[] tongueScale = new double[FLAME_COUNT];
    private final Random rand = new Random();

    public PuzzleBrazier(int xPos, int yPos, String puzzleId, int puzzleOrder, boolean requireNight, String rewardFlag) {
        super(ObjType.PUZZLE_BRAZIER, xPos, yPos);
        this.puzzleId = (puzzleId != null && !puzzleId.isBlank()) ? puzzleId : "DEFAULT_BRAZIER";
        this.puzzleOrder = puzzleOrder;
        this.requireNight = requireNight;
        this.rewardFlag = rewardFlag;

        initHitBox(HB_WID, HB_HEI);
        this.hitBox.x = xPos + (TILES_SIZE - HB_WID) / 2.0;
        this.hitBox.y = (yPos + TILES_SIZE) - HB_HEI;

        for (int i = 0; i < FLAME_COUNT; i++) {
            tongueOffsetX[i] = ((i / (double) (FLAME_COUNT - 1)) - 0.5) * scale(12);
            tonguePhase[i] = rand.nextDouble() * Math.PI * 2.0;
            tongueScale[i] = 0.78 + rand.nextDouble() * 0.42;
        }
    }

    @Override
    public void configure(GameContext context) {
        this.context = context;
        if (context.getLevelManager() != null && context.getLevelManager().getCurrentLevel() != null) {
            int[][] lvlData = context.getLevelManager().getCurrentLevel().getLvlData();
            double groundY = CollisionDetector.getGroundY(hitBox.getCenterX(), yPos, lvlData);
            this.hitBox.y = groundY - HB_HEI;
        }
        if (rewardFlag != null && !rewardFlag.isBlank() && context.getWorldMemoryManager().hasFlag(rewardFlag)) {
            this.solved = true;
            this.lit = (this.puzzleOrder > 0);
        }
    }

    @Override
    public boolean requiresSpriteSheet() {
        return false;
    }

    @Override
    public boolean emitsDynamicLightCutout() {
        return lit;
    }

    @Override
    public void onPlayerFlame(Rectangle2D.Double flameBox, GameContext ctx) {
        tryIgnite(ctx);
    }

    @Override
    public void onProjectileHit(Projectile projectile, GameContext ctx) {
        if (projectile instanceof Fireball && !lit) {
            tryIgnite(ctx);
            projectile.setAlive(false);
        }
    }

    private void tryIgnite(GameContext ctx) {
        if (lit || solved || cooldownTicks > 0 || ctx == null) return;

        List<PuzzleBrazier> group = getPuzzleGroup(ctx);
        for (PuzzleBrazier b : group) {
            if (b.pendingVerdictTicks > 0) return;
        }
        this.cooldownTicks = 48;

        if (requireNight && !isDarkHours(ctx)) {
            Audio.getInstance().getAudioPlayer().playBlockSound("Enemy");
            ctx.getEffectManager().spawnDustParticles(hitBox.getCenterX(), hitBox.y + scale(8), 6, DustType.IMPACT, 0, null);
            ctx.getEffectManager().spawnDamageNumber("ONLY AT NIGHT", hitBox.getCenterX(), hitBox.y, new Color(165, 205, 235));
            return;
        }

        int requiredCount = 0;
        int litCount = 0;
        for (PuzzleBrazier b : group) {
            if (b.puzzleOrder > 0) requiredCount++;
            if (b.isLit()) litCount++;
        }

        this.lit = true;
        this.litStep = litCount + 1;
        Audio.getInstance().getAudioPlayer().playSound(Sound.FIREBALL);
        EventBus.getInstance().publish(new ScreenShakeEvent(6, 3.0));
        ctx.getEffectManager().spawnDustParticles(hitBox.getCenterX(), hitBox.y + scale(8), 12, DustType.PLAYER_BURN, 0, null);

        if (this.litStep >= requiredCount && requiredCount > 0) {
            boolean allCorrect = true;
            for (PuzzleBrazier b : group) {
                if (b.puzzleOrder > 0) {
                    if (!b.lit || b.litStep != b.puzzleOrder) {
                        allCorrect = false;
                        break;
                    }
                }
                else if (b.lit) {
                    allCorrect = false;
                    break;
                }
            }
            this.pendingVerdictTicks = VERDICT_DELAY_TICKS;
            this.pendingVerdictSuccess = allCorrect;
        }
    }

    private void resolveVerdict() {
        if (context == null) return;
        List<PuzzleBrazier> group = getPuzzleGroup(context);

        if (pendingVerdictSuccess) {
            for (PuzzleBrazier b : group) {
                b.markSolved();
            }
            Audio.getInstance().getAudioPlayer().playSound(Sound.LIGHTNING_1);
            EventBus.getInstance().publish(new ScreenShakeEvent(22, 9.5));
            context.getScreenEffectsManager().triggerLightningStrobe(new Color(220, 35, 55), 145, false);
            if (rewardFlag != null && !rewardFlag.isBlank()) {
                context.getWorldMemoryManager().addFlag(rewardFlag);
                context.getObjectManager().applyObjectMetadata();
            }
            Player player = context.getPlayer();
            if (player != null) {
                context.getEffectManager().spawnDamageNumber("THE SHRINE AWAKENS", player.getHitBox().getCenterX(), player.getHitBox().y - scale(10), new Color(255, 85, 95));
            }
        }
        else {
            for (PuzzleBrazier b : group) {
                b.snuffOut(context);
            }
            EventBus.getInstance().publish(new ScreenShakeEvent(16, 8.0));
            context.getScreenEffectsManager().triggerLightningStrobe(new Color(220, 25, 45), 145, false);

            Player player = context.getPlayer();
            if (player != null) {
                player.changeHealth(-WRONG_ORDER_DAMAGE, this);
                context.getEffectManager().spawnDamageNumber("FALSE SEQUENCE!", player.getHitBox().getCenterX(), player.getHitBox().y - scale(10), new Color(255, 65, 75));
            }
        }
    }

    public void snuffOut(GameContext ctx) {
        boolean wasLit = this.lit;
        this.lit = false;
        this.litStep = 0;
        this.cooldownTicks = 48;
        if (wasLit && ctx != null) {
            ctx.getEffectManager().spawnDustParticles(hitBox.getCenterX(), hitBox.y + scale(8), 12, DustType.IMPACT_SPARK, 0, null);
        }
    }

    public void markSolved() {
        this.solved = true;
        this.lit = (this.puzzleOrder > 0);
    }

    private List<PuzzleBrazier> getPuzzleGroup(GameContext ctx) {
        List<PuzzleBrazier> group = new ArrayList<>();
        for (PuzzleBrazier b : ctx.getObjectManager().getObjects(PuzzleBrazier.class)) {
            if (b.isAlive() && Objects.equals(this.puzzleId, b.puzzleId)) {
                group.add(b);
            }
        }
        return group;
    }

    private boolean isDarkHours(GameContext ctx) {
        if (ctx.getTimeCycleManager() == null) return true;
        return ctx.getTimeCycleManager().isNight() || ctx.getTimeCycleManager().getNightFactor() >= 0.5f;
    }

    private void ensureTrimmed(BufferedImage raw) {
        if (trimmedSprite != null || raw == null) return;
        int w = raw.getWidth(), h = raw.getHeight();
        int minX = w, minY = h, maxX = 0, maxY = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (((raw.getRGB(x, y) >>> 24) & 0xFF) > 16) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        trimmedSprite = (minX <= maxX && minY <= maxY) ? raw.getSubimage(minX, minY, maxX - minX + 1, maxY - minY + 1) : raw;
    }

    @Override
    public void update() {
        if (cooldownTicks > 0) cooldownTicks--;
        if (pendingVerdictTicks > 0) {
            pendingVerdictTicks--;
            if (pendingVerdictTicks == 0) {
                resolveVerdict();
            }
        }

        flameTime += 0.14;
        if (flameTime > Math.PI * 200.0) flameTime -= Math.PI * 200.0;

        if (lit && context != null) {
            sparkTick++;
            if (sparkTick >= 16) {
                sparkTick = 0;
                double px = hitBox.getCenterX() + (rand.nextDouble() - 0.5) * scale(8);
                double py = hitBox.y + scale(6);
                context.getEffectManager().spawnDustParticles(px, py, 1, DustType.PLAYER_BURN, 0, null);
            }
        }
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset, BufferedImage[] animations) {
        if (animations != null && animations.length > 0 && animations[0] != null) {
            ensureTrimmed(animations[0]);
            int drawX = (int) Math.round(hitBox.getCenterX() - DRAW_WID / 2.0 - xLevelOffset);
            int drawY = (int) Math.round(hitBox.getMaxY() - DRAW_HEI + scale(2) - yLevelOffset);
            g.drawImage(trimmedSprite, drawX, drawY, DRAW_WID, DRAW_HEI, null);
        }
        hitBoxRenderer(g, xLevelOffset, yLevelOffset, Color.RED);
    }

    @Override
    public void renderPostOverlay(Graphics g, int xLevelOffset, int yLevelOffset) {
        int cx = (int) Math.round(hitBox.getCenterX() - xLevelOffset);
        int drawTopY = (int) Math.round(hitBox.getMaxY() - DRAW_HEI + scale(2) - yLevelOffset);
        int bowlY = drawTopY + (int) Math.round(DRAW_HEI * 0.12);

        if (lit) {
            renderCrimsonFire(g, cx, bowlY);
        }
        else if (context != null && (!requireNight || isDarkHours(context))) {
            renderDormantGlint(g, cx, bowlY);
        }
    }

    private void renderDormantGlint(Graphics g, int cx, int bowlY) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        float pulse = (float) (0.45 + 0.40 * Math.sin(flameTime * 0.25 + puzzleOrder));
        int r = scale(9);
        RadialGradientPaint hint = new RadialGradientPaint(
                new Point2D.Float(cx, bowlY), r,
                new float[]{0.0f, 1.0f},
                new Color[]{new Color(220, 55, 70, (int) (95 * pulse)), new Color(160, 20, 35, 0)}
        );
        g2d.setPaint(hint);
        g2d.fillOval(cx - r, bowlY - r, r * 2, r * 2);
        g2d.dispose();
    }

    private void renderCrimsonFire(Graphics g, int cx, int bowlY) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        double pulse = 0.90 + 0.10 * Math.sin(flameTime * 1.6 + puzzleOrder);
        int glowR = (int) (scale(36) * pulse);
        RadialGradientPaint halo = new RadialGradientPaint(
                new Point2D.Float(cx, bowlY - scale(6)), glowR,
                new float[]{0.0f, 0.48f, 1.0f},
                new Color[]{new Color(255, 75, 45, 130), new Color(195, 24, 38, 55), new Color(140, 10, 25, 0)}
        );
        g2d.setPaint(halo);
        g2d.fillOval(cx - glowR, bowlY - scale(6) - glowR, glowR * 2, glowR * 2);

        for (int i = 0; i < FLAME_COUNT; i++) {
            double bx = cx + tongueOffsetX[i];
            double phase = flameTime + tonguePhase[i];
            double sway = Math.sin(phase * 1.4) * (2.2 * SCALE);
            double stretch = 0.80 + 0.24 * Math.cos(phase * 1.8);
            double w = (6.4 * SCALE) * tongueScale[i];
            double h = (14.5 * SCALE) * tongueScale[i] * stretch;

            drawFlameTear(g2d, bx, bowlY, w * 1.15, h * 1.12, sway, new Color(185, 22, 38, 205));
            drawFlameTear(g2d, bx, bowlY, w * 0.78, h * 0.82, sway * 0.7, new Color(255, 92, 30, 225));
            drawFlameTear(g2d, bx, bowlY, w * 0.42, h * 0.48, sway * 0.4, new Color(255, 232, 148, 240));
        }

        g2d.dispose();
    }

    private void drawFlameTear(Graphics2D g2d, double baseX, double baseY, double width, double height, double tipSway, Color color) {
        double hw = width * 0.5;
        Path2D.Double path = new Path2D.Double();
        path.moveTo(baseX - hw, baseY);
        path.quadTo(baseX - hw * 1.1, baseY - height * 0.55, baseX + tipSway, baseY - height);
        path.quadTo(baseX + hw * 1.1, baseY - height * 0.55, baseX + hw, baseY);
        path.closePath();
        g2d.setColor(color);
        g2d.fill(path);
    }

    public boolean isLit() {
        return lit;
    }

    @Override
    public void hitBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset, Color color) {
        renderHitBox(g, xLevelOffset, yLevelOffset, color);
    }

    @Override
    public void attackBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset) {

    }
}