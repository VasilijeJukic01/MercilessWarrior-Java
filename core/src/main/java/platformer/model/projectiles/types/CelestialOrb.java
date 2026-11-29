package platformer.model.projectiles.types;

import platformer.animation.SpriteManager;
import platformer.audio.Audio;
import platformer.audio.types.Sound;
import platformer.core.GameContext;
import platformer.model.effects.particles.DustType;
import platformer.model.entities.player.Player;
import platformer.model.entities.player.PlayerAction;
import platformer.model.gameObjects.ObjectManager;
import platformer.model.projectiles.PRType;
import platformer.model.projectiles.Projectile;

import java.awt.*;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

import static platformer.constants.Constants.*;

/**
 * Rotating Celestial Orb supporting STANDARD vortex, SKY_DROP ceiling curtain, and SIDE_WALL horizontal sweeps.
 */
public class CelestialOrb extends Projectile {

    public enum Mode {
        STANDARD,
        SKY_DROP,
        SIDE_WALL
    }

    private static final double BASE_SPEED = 1.65 * SCALE;
    private static final double ROTATION_SPEED = 0.028 * SCALE;
    private static final int MAX_LIFETIME = 440;
    private static final int SKY_DROP_TELEGRAPH_TICKS = 90;
    private static final int SIDE_WALL_TELEGRAPH_TICKS = 58;
    private static final int TRAIL_LEN = 5;

    private static final Color EMERALD_TELEGRAPH = new Color(95, 255, 170);
    private static final Color GOLD_TELEGRAPH = new Color(255, 215, 65);
    private static final Color CYAN_DASH_TELEGRAPH = new Color(80, 240, 255);

    private static BufferedImage[] cachedGoldenAnimations;
    private static BufferedImage[] cachedCyanAnimations;

    private final BufferedImage[] animations;
    private final Mode mode;
    private final double vx, vy;
    private final boolean dashWall;
    private final boolean golden;
    private double rotationAngle = 0;
    private int lifeTicks = 0;
    private int warmupTicks = 0;
    private double floorWorldY = GAME_HEIGHT;

    private final double[] trailX = new double[TRAIL_LEN];
    private final double[] trailY = new double[TRAIL_LEN];
    private int trailCount = 0;
    private int trailHead = 0;

    public CelestialOrb(int xPos, int yPos, double angle, boolean golden, double speedMult) {
        super(PRType.CELESTIAL_ORB, null);
        super.animate = true;
        this.golden = golden;
        this.mode = Mode.STANDARD;
        this.dashWall = false;
        this.animations = golden ? getGoldenAnimations() : (dashWall ? getCyanAnimations() : SpriteManager.getInstance().getRoricProjectileAnimations()[2]);
        double spd = BASE_SPEED * speedMult;
        this.vx = Math.cos(angle) * spd;
        this.vy = Math.sin(angle) * spd;
        initHitBox(xPos, yPos);
    }

    public static CelestialOrb createSkyDrop(int xPos, int skyY, double floorY, double dropSpeed) {
        return new CelestialOrb(Mode.SKY_DROP, xPos, skyY, 0, dropSpeed, floorY, false, false);
    }

    public static CelestialOrb createGoldenSkyDrop(int xPos, int skyY, double floorY, double dropSpeed) {
        return new CelestialOrb(Mode.SKY_DROP, xPos, skyY, 0, dropSpeed, floorY, false, true);
    }

    public static CelestialOrb createSideWall(int startX, int laneY, double horizontalSpeed) {
        return new CelestialOrb(Mode.SIDE_WALL, startX, laneY, horizontalSpeed, 0, GAME_HEIGHT, false, false);
    }

    public static CelestialOrb createDashSideWall(int startX, int laneY, double horizontalSpeed) {
        return new CelestialOrb(Mode.SIDE_WALL, startX, laneY, horizontalSpeed, 0, GAME_HEIGHT, true, false);
    }

    private CelestialOrb(Mode mode, int xPos, int yPos, double vx, double vy, double floorWorldY, boolean dashWall, boolean golden) {
        super(PRType.CELESTIAL_ORB, null);
        super.animate = true;
        this.golden = golden;
        this.animations = golden ? getGoldenAnimations() : SpriteManager.getInstance().getRoricProjectileAnimations()[2];
        this.mode = mode;
        this.vx = vx;
        this.vy = vy;
        this.floorWorldY = floorWorldY;
        this.dashWall = dashWall;
        initHitBox(xPos, yPos);
    }

    private static synchronized BufferedImage[] getGoldenAnimations() {
        if (cachedGoldenAnimations != null) return cachedGoldenAnimations;
        BufferedImage[] srcFrames = SpriteManager.getInstance().getRoricProjectileAnimations()[2];
        cachedGoldenAnimations = new BufferedImage[srcFrames.length];

        for (int i = 0; i < srcFrames.length; i++) {
            BufferedImage src = srcFrames[i];
            int w = src.getWidth();
            int h = src.getHeight();
            BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);

            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int argb = src.getRGB(x, y);
                    int a = (argb >>> 24) & 0xFF;
                    if (a == 0) continue;

                    int r = (argb >> 16) & 0xFF;
                    int g = (argb >> 8) & 0xFF;
                    int b = argb & 0xFF;

                    double lum = Math.min(1.0, (0.25 * r + 0.65 * g + 0.10 * b) / 235.0);
                    int nr = (int) Math.min(255, 220 + lum * 35);
                    int ng = (int) Math.min(255, 130 + lum * 115);
                    int nb = (int) Math.min(255, 15 + Math.pow(lum, 2.2) * 165);

                    dst.setRGB(x, y, (a << 24) | (nr << 16) | (ng << 8) | nb);
                }
            }
            cachedGoldenAnimations[i] = dst;
        }
        return cachedGoldenAnimations;
    }

    private static synchronized BufferedImage[] getCyanAnimations() {
        if (cachedCyanAnimations != null) return cachedCyanAnimations;
        BufferedImage[] srcFrames = SpriteManager.getInstance().getRoricProjectileAnimations()[2];
        cachedCyanAnimations = new BufferedImage[srcFrames.length];

        for (int i = 0; i < srcFrames.length; i++) {
            BufferedImage src = srcFrames[i];
            int w = src.getWidth(), h = src.getHeight();
            BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);

            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int argb = src.getRGB(x, y);
                    int a = (argb >>> 24) & 0xFF;
                    if (a == 0) continue;

                    int r = (argb >> 16) & 0xFF;
                    int g = (argb >> 8) & 0xFF;
                    int b = argb & 0xFF;
                    double lum = Math.min(1.0, (0.20 * r + 0.70 * g + 0.10 * b) / 235.0);
                    int nr = (int) Math.min(255, 20 + Math.pow(lum, 2.0) * 185);
                    int ng = (int) Math.min(255, 195 + lum * 60);
                    int nb = (int) Math.min(255, 235 + lum * 20);

                    dst.setRGB(x, y, (a << 24) | (nr << 16) | (ng << 8) | nb);
                }
            }
            cachedCyanAnimations[i] = dst;
        }
        return cachedCyanAnimations;
    }

    private void initHitBox(int xPos, int yPos) {
        double size = CELESTIAL_ORB_WID / (1.65 * SCALE);
        super.hitBox = new Rectangle2D.Double(xPos - size * 0.5, yPos - size * 0.5, size, size);
    }

    @Override
    public void update(Player player, ObjectManager objectManager, int[][] levelData) {
        lifeTicks++;
        if (lifeTicks >= MAX_LIFETIME) {
            alive = false;
            return;
        }
        rotationAngle += ROTATION_SPEED;
        if (animate) updateAnimation();

        switch (mode) {
            case STANDARD -> {
                recordTrail();
                hitBox.x += vx;
                hitBox.y += vy;
            }
            case SKY_DROP -> {
                if (warmupTicks < SKY_DROP_TELEGRAPH_TICKS) {
                    warmupTicks++;
                    rotationAngle += ROTATION_SPEED * 1.6;
                    if (warmupTicks == SKY_DROP_TELEGRAPH_TICKS && !golden) {
                        Audio.getInstance().getAudioPlayer().playSound(Sound.LANCER_ORB_LAUNCH);
                    }
                    return;
                }
                recordTrail();
                hitBox.y += vy;
                if (hitBox.getMaxY() >= floorWorldY) {
                    alive = false;
                }
            }
            case SIDE_WALL -> {
                if (warmupTicks < SIDE_WALL_TELEGRAPH_TICKS) {
                    warmupTicks++;
                    rotationAngle += ROTATION_SPEED * 1.6;
                    if (warmupTicks == SIDE_WALL_TELEGRAPH_TICKS) {
                        Audio.getInstance().getAudioPlayer().playSound(Sound.LANCER_ORB_LAUNCH);
                    }
                    return;
                }
                recordTrail();
                hitBox.x += vx;
            }
        }
    }

    @Override
    public void onPlayerHit(Player player, GameContext context) {
        if (golden) {
            player.changeHealth(12.0);
            player.changeStamina(8.0);
            Audio.getInstance().getAudioPlayer().playSound(Sound.COIN_PICK);
            context.getEffectManager().spawnDustParticles(hitBox.getCenterX(), hitBox.getCenterY(), 12, DustType.CRITICAL_HIT, 0, null);
            this.alive = false;
            return;
        }
        if (player.checkAction(PlayerAction.DASH)) return;
        super.onPlayerHit(player, context);
    }

    @Override
    public boolean hasHitLevel(int[][] lvlData) {
        if (mode == Mode.SIDE_WALL || mode == Mode.SKY_DROP) {
            double centerX = hitBox.getCenterX();
            return centerX < -TILES_SIZE || centerX > (lvlData.length + 1) * TILES_SIZE;
        }
        return super.hasHitLevel(lvlData);
    }

    @Override
    public boolean isHarmful() {
        if (mode == Mode.SKY_DROP && warmupTicks < SKY_DROP_TELEGRAPH_TICKS) return false;
        if (mode == Mode.SIDE_WALL && warmupTicks < SIDE_WALL_TELEGRAPH_TICKS) return false;
        return true;
    }

    @Override
    public boolean isDeflectableByArenaShield() {
        return !golden;
    }

    private void recordTrail() {
        if (lifeTicks % 2 == 0) {
            trailX[trailHead] = hitBox.getCenterX();
            trailY[trailHead] = hitBox.getCenterY();
            trailHead = (trailHead + 1) % TRAIL_LEN;
            if (trailCount < TRAIL_LEN) trailCount++;
        }
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        int centerX = (int) (hitBox.getCenterX() - xLevelOffset);
        int centerY = (int) (hitBox.getCenterY() - yLevelOffset);

        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        if (mode == Mode.SKY_DROP && warmupTicks < SKY_DROP_TELEGRAPH_TICKS) {
            renderSkyDropTelegraph(g2d, centerX, centerY, yLevelOffset);
        }
        else if (mode == Mode.SIDE_WALL && warmupTicks < SIDE_WALL_TELEGRAPH_TICKS) {
            renderSideWallTelegraph(g2d, centerX, centerY);
        }

        if (trailCount > 0) renderOrbTrail(g2d, xLevelOffset, yLevelOffset);
        if (golden) {
            int haloR = scale(15);
            RadialGradientPaint goldHalo = new RadialGradientPaint(
                    new Point2D.Float(centerX, centerY), haloR,
                    new float[]{0.0f, 1.0f},
                    new Color[]{new Color(255, 230, 95, 130), new Color(255, 160, 20, 0)}
            );
            g2d.setPaint(goldHalo);
            g2d.fillOval(centerX - haloR, centerY - haloR, haloR * 2, haloR * 2);
        }
        else if (dashWall) {
            int haloR = scale(14);
            RadialGradientPaint cyanHalo = new RadialGradientPaint(
                    new Point2D.Float(centerX, centerY), haloR,
                    new float[]{0.0f, 1.0f},
                    new Color[]{new Color(95, 245, 255, 125), new Color(0, 150, 220, 0)}
            );
            g2d.setPaint(cyanHalo);
            g2d.fillOval(centerX - haloR, centerY - haloR, haloR * 2, haloR * 2);
        }

        double scaleBoost = golden ? 0.88 : 0.80;
        if (mode == Mode.SKY_DROP && warmupTicks < SKY_DROP_TELEGRAPH_TICKS) {
            scaleBoost = 0.60 + 0.35 * ((double) warmupTicks / SKY_DROP_TELEGRAPH_TICKS);
        }
        else if (mode == Mode.SIDE_WALL && warmupTicks < SIDE_WALL_TELEGRAPH_TICKS) {
            scaleBoost = 0.65 + 0.35 * ((double) warmupTicks / SIDE_WALL_TELEGRAPH_TICKS);
        }
        int renderWidth = (int) (CELESTIAL_ORB_WID * scaleBoost);
        int renderHeight = (int) (CELESTIAL_ORB_HEI * scaleBoost);

        g2d.translate(centerX, centerY);
        g2d.rotate(rotationAngle);
        g2d.drawImage(animations[animIndex], -renderWidth / 2, -renderHeight / 2, renderWidth, renderHeight, null);
        g2d.dispose();

        renderHitBox(g, xLevelOffset, yLevelOffset, golden ? Color.YELLOW : Color.RED);
    }

    private void renderSkyDropTelegraph(Graphics2D g2d, int cx, int cy, int yLevelOffset) {
        float progress = (float) warmupTicks / SKY_DROP_TELEGRAPH_TICKS;
        int floorScreenY = (int) (floorWorldY - yLevelOffset);
        int alpha = (int) (45 + 145 * progress);
        Color col = golden ? GOLD_TELEGRAPH : EMERALD_TELEGRAPH;

        g2d.setColor(new Color(col.getRed(), col.getGreen(), col.getBlue(), alpha));
        g2d.setStroke(new BasicStroke((2.0f - 0.8f * progress) * SCALE));
        g2d.drawLine(cx, cy, cx, floorScreenY);

        int dotW = scale(12);
        g2d.fillRect(cx - dotW / 2, floorScreenY - scale(3), dotW, scale(3));
    }

    private void renderSideWallTelegraph(Graphics2D g2d, int cx, int cy) {
        float progress = (float) warmupTicks / SIDE_WALL_TELEGRAPH_TICKS;
        int dir = (vx >= 0) ? 1 : -1;
        int endX = cx + dir * (int) (GAME_WIDTH * 0.85);
        int alpha = (int) (60 + 160 * progress);
        Color col = dashWall ? CYAN_DASH_TELEGRAPH : GOLD_TELEGRAPH;

        g2d.setColor(new Color(col.getRed(), col.getGreen(), col.getBlue(), alpha));
        g2d.setStroke(new BasicStroke((2.6f - 1.1f * progress) * SCALE));
        g2d.drawLine(cx, cy, endX, cy);
    }

    private void renderOrbTrail(Graphics2D g2d, int xLevelOffset, int yLevelOffset) {
        Color trailCol = golden ? GOLD_TELEGRAPH : (dashWall ? CYAN_DASH_TELEGRAPH : EMERALD_TELEGRAPH);
        for (int i = 0; i < trailCount; i++) {
            int idx = (trailHead - 1 - i + TRAIL_LEN) % TRAIL_LEN;
            float ratio = 1.0f - ((float) i / TRAIL_LEN);
            int r = Math.max(2, (int) (5.0 * SCALE * ratio));
            int tx = (int) (trailX[idx] - xLevelOffset);
            int ty = (int) (trailY[idx] - yLevelOffset);
            g2d.setColor(new Color(trailCol.getRed(), trailCol.getGreen(), trailCol.getBlue(), (int) (95 * ratio)));
            g2d.fillOval(tx - r, ty - r, r * 2, r * 2);
        }
    }

    @Override
    public Shape getShapeBounds() {
        return hitBox;
    }
}