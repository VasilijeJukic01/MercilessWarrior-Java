package platformer.world.gameObjects.objects;

import platformer.engine.audio.Audio;
import platformer.engine.audio.types.Sound;
import platformer.engine.core.GameContext;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.BarricadeDestroyedEvent;
import platformer.engine.event.events.ObjectStatePersistedEvent;
import platformer.engine.event.events.effects.ScreenShakeEvent;
import platformer.vfx.effects.EffectManager;
import platformer.vfx.effects.particles.DustType;
import platformer.world.gameObjects.GameObject;
import platformer.world.gameObjects.ObjType;
import platformer.gameplay.projectiles.Projectile;
import platformer.gameplay.projectiles.types.Fireball;
import platformer.shared.utils.ImageUtils;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.Random;

import static platformer.shared.constants.Constants.*;

/**
 * A solid tunnel barricade that blocks passage until slashed or burned with fire spells.
 * Handles procedural hit-shake, progressive burning flames, charred ember tinting, and 8-piece chunk shattering.
 */
public class Barricade extends GameObject {

    public enum State {
        INTACT,
        BURNING,
        BREAKING
    }

    private static final int CHUNK_COLS = 2;
    private static final int CHUNK_ROWS = 4;
    private static final int CHUNK_COUNT = CHUNK_COLS * CHUNK_ROWS;
    private static final int BREAK_DURATION_TICKS = 70;
    private static final int FLAME_TONGUE_COUNT = 10;

    private final int tileX, tileY;
    private final int maxHealth;
    private int health;

    private State state = State.INTACT;
    private int hitCooldown = 0;
    private int shakeTicks = 0;
    private int hitFlashTicks = 0;
    private double burnProgress = 0.0;
    private int burnParticleTick = 0;
    private double flameTime = 0.0;
    private int breakTimer = 0;
    private boolean burnedCollapse = false;

    private BufferedImage trimmedSprite;
    private BufferedImage tintBuffer;
    private BufferedImage[] cachedChunks;
    private final double[] chunkOffsetX = new double[CHUNK_COUNT];
    private final double[] chunkOffsetY = new double[CHUNK_COUNT];
    private final double[] chunkVelX = new double[CHUNK_COUNT];
    private final double[] chunkVelY = new double[CHUNK_COUNT];
    private final double[] chunkAngle = new double[CHUNK_COUNT];
    private final double[] chunkAngularVel = new double[CHUNK_COUNT];

    private final double[] flameNormX = new double[FLAME_TONGUE_COUNT];
    private final double[] flameNormY = new double[FLAME_TONGUE_COUNT];
    private final double[] flamePhase = new double[FLAME_TONGUE_COUNT];
    private final double[] flameScale = new double[FLAME_TONGUE_COUNT];

    private EffectManager effectManager;
    private final Random rand = new Random();

    public Barricade(ObjType objType, int xPos, int yPos) {
        super(objType, xPos, yPos);
        this.tileX = xPos / TILES_SIZE;
        this.tileY = yPos / TILES_SIZE;
        this.maxHealth = 50;
        this.health = maxHealth;

        initHitBox(BARRICADE_HB_WID, BARRICADE_HB_HEI);
        this.hitBox.x = xPos + (TILES_SIZE - BARRICADE_HB_WID) / 2.0;
        this.hitBox.y = (yPos + TILES_SIZE) - BARRICADE_HB_HEI + (int)(15 * SCALE);
        initFlameTongues();
    }

    private void initFlameTongues() {
        for (int i = 0; i < FLAME_TONGUE_COUNT; i++) {
            flameNormX[i] = 0.14 + rand.nextDouble() * 0.72;
            flameNormY[i] = 0.18 + ((double) i / FLAME_TONGUE_COUNT) * 0.78;
            flamePhase[i] = rand.nextDouble() * Math.PI * 2.0;
            flameScale[i] = 0.75 + rand.nextDouble() * 0.55;
        }
    }

    public void setEffectManager(EffectManager effectManager) {
        this.effectManager = effectManager;
    }

    public boolean isSolidActive() {
        return alive && state != State.BREAKING;
    }

    /**
     * Handles a melee sword strike. Wood barricades crack and shatter after 3 hits; Briar barricades deflect blades.
     */
    public void hitBySword(int slashDirSign) {
        if (!isSolidActive() || hitCooldown > 0 || state == State.BURNING) return;
        hitCooldown = 18;

        if (objType == ObjType.BRIAR_BARRICADE) {
            shakeTicks = 12;
            Audio.getInstance().getAudioPlayer().playBlockSound("Enemy");
            if (effectManager != null) {
                effectManager.spawnDustParticles(hitBox.getCenterX(), hitBox.getCenterY(), 6, DustType.HERB_CUT, slashDirSign, null);
                effectManager.spawnDamageNumber("NEEDS FIRE", hitBox.getCenterX(), hitBox.y + scale(18), new Color(255, 175, 70));
            }
            return;
        }

        health--;
        shakeTicks = 20;
        hitFlashTicks = 12;
        Audio.getInstance().getAudioPlayer().playCrateSound();
        Audio.getInstance().getAudioPlayer().playHitSound();
        EventBus.getInstance().publish(new ScreenShakeEvent(6, 3.5));

        if (effectManager != null) {
            effectManager.spawnDustParticles(hitBox.getCenterX(), hitBox.getCenterY(), 10, DustType.IMPACT, slashDirSign, null);
            effectManager.spawnDustParticles(hitBox.getCenterX(), hitBox.getCenterY(), 6, DustType.HERB_CUT, slashDirSign, null);
        }

        if (health <= 0) {
            shatter(slashDirSign, false);
        }
    }

    /**
     * Applies sustained Flame spell heat, igniting either barricade type and accelerating burn collapse.
     */
    public void applyFlameTick() {
        if (!isSolidActive()) return;
        if (state == State.INTACT) {
            state = State.BURNING;
            burnProgress = 0.08;
            shakeTicks = 10;
        }
        else if (state == State.BURNING) {
            burnProgress += 0.011;
        }
    }

    /**
     * Ignites the barricade immediately upon Fireball impact.
     */
    public void igniteByFireball() {
        if (!isSolidActive()) return;
        state = State.BURNING;
        burnProgress = Math.max(burnProgress, 0.28);
        shakeTicks = 16;
        Audio.getInstance().getAudioPlayer().playSound(Sound.FIREBALL);
        EventBus.getInstance().publish(new ScreenShakeEvent(8, 4.5));
        if (effectManager != null) {
            effectManager.spawnDustParticles(hitBox.getCenterX(), hitBox.getCenterY(), 14, DustType.PLAYER_BURN, 0, null);
        }
    }

    private void shatter(int pushDirSign, boolean burned) {
        state = State.BREAKING;
        breakTimer = 0;
        burnedCollapse = burned;

        Audio.getInstance().getAudioPlayer().playCrateSound();
        EventBus.getInstance().publish(new ScreenShakeEvent(12, 6.0));
        EventBus.getInstance().publish(new BarricadeDestroyedEvent(this));
        EventBus.getInstance().publish(new ObjectStatePersistedEvent(this));

        if (effectManager != null) {
            if (burned) {
                effectManager.spawnDustParticles(hitBox.getCenterX(), hitBox.getCenterY(), 22, DustType.PLAYER_BURN, 0, null);
                effectManager.spawnDustParticles(hitBox.getCenterX(), hitBox.getCenterY(), 10, DustType.CRITICAL_HIT, 0, null);
            }
            else {
                effectManager.spawnDustParticles(hitBox.getCenterX(), hitBox.getCenterY(), 18, DustType.IMPACT, pushDirSign, null);
                effectManager.spawnDustParticles(hitBox.getCenterX(), hitBox.getCenterY(), 12, DustType.HERB_CUT, pushDirSign, null);
            }
        }

        double dirBias = (pushDirSign == 0) ? 0.0 : (pushDirSign * 0.45 * SCALE);
        for (int i = 0; i < CHUNK_COUNT; i++) {
            int col = i % CHUNK_COLS;
            double side = (col == 0) ? -1.0 : 1.0;
            chunkOffsetX[i] = 0;
            chunkOffsetY[i] = 0;
            chunkVelX[i] = side * (0.28 + rand.nextDouble() * 0.45) * SCALE + dirBias;
            chunkVelY[i] = burned ? -(0.22 + rand.nextDouble() * 0.55) * SCALE : -(0.45 + rand.nextDouble() * 0.65) * SCALE;
            chunkAngle[i] = 0;
            chunkAngularVel[i] = side * (0.02 + rand.nextDouble() * 0.03);
        }
    }

    @Override
    public void update() {
        if (!alive) return;
        if (hitCooldown > 0) hitCooldown--;
        if (shakeTicks > 0) shakeTicks--;
        if (hitFlashTicks > 0) hitFlashTicks--;
        flameTime += 0.16;

        if (state == State.BURNING) {
            burnProgress += 0.0068;
            burnParticleTick++;
            if (burnParticleTick >= 6 && effectManager != null) {
                burnParticleTick = 0;
                double px = hitBox.x + rand.nextDouble() * hitBox.width;
                double py = hitBox.y + rand.nextDouble() * hitBox.height;
                effectManager.spawnDustParticles(px, py, 2, DustType.PLAYER_BURN, 0, null);
            }
            if (burnProgress >= 1.0) {
                burnProgress = 1.0;
                shatter(0, true);
            }
        }
        else if (state == State.BREAKING) {
            breakTimer++;
            double grav = burnedCollapse ? (0.025 * SCALE) : (0.055 * SCALE);
            for (int i = 0; i < CHUNK_COUNT; i++) {
                chunkOffsetX[i] += chunkVelX[i];
                chunkOffsetY[i] += chunkVelY[i];
                chunkVelY[i] += grav;
                chunkAngle[i] += chunkAngularVel[i];
            }
            if (breakTimer >= BREAK_DURATION_TICKS) {
                alive = false;
            }
        }
    }

    private void ensurePrepared(BufferedImage rawSprite) {
        if (trimmedSprite != null || rawSprite == null) return;
        trimmedSprite = trimTransparentBounds(rawSprite);
        cachedChunks = new BufferedImage[CHUNK_COUNT];

        int w = trimmedSprite.getWidth();
        int h = trimmedSprite.getHeight();
        int cellW = Math.max(1, w / CHUNK_COLS);
        int cellH = Math.max(1, h / CHUNK_ROWS);

        for (int r = 0; r < CHUNK_ROWS; r++) {
            for (int c = 0; c < CHUNK_COLS; c++) {
                int sx = c * cellW;
                int sy = r * cellH;
                int cw = (c == CHUNK_COLS - 1) ? (w - sx) : cellW;
                int ch = (r == CHUNK_ROWS - 1) ? (h - sy) : cellH;
                cachedChunks[r * CHUNK_COLS + c] = trimmedSprite.getSubimage(sx, sy, Math.max(1, cw), Math.max(1, ch));
            }
        }
    }

    private static BufferedImage trimTransparentBounds(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        int minX = w, minY = h, maxX = 0, maxY = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (((img.getRGB(x, y) >>> 24) & 0xFF) > 16) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (minX > maxX || minY > maxY) return img;
        return img.getSubimage(minX, minY, maxX - minX + 1, maxY - minY + 1);
    }

    @Override
    public void render(Graphics g, int xLevelOffset, int yLevelOffset, BufferedImage[] animations) {
        if (!alive || animations == null || animations.length == 0 || animations[0] == null) return;
        ensurePrepared(animations[0]);

        int baseDrawX = (int) Math.round(hitBox.getCenterX() - (BARRICADE_WID / 2.0) - xLevelOffset);
        int baseDrawY = (int) Math.round(hitBox.y - yLevelOffset);

        if (state == State.BREAKING && cachedChunks != null) {
            renderShatteringChunks(g, baseDrawX, baseDrawY);
            return;
        }

        int jitterX = 0, jitterY = 0;
        if (shakeTicks > 0) {
            double amp = (shakeTicks / 20.0) * 2.8 * SCALE;
            jitterX = (int) Math.round(Math.sin(shakeTicks * 1.9) * amp);
            jitterY = (int) Math.round(Math.cos(shakeTicks * 2.3) * (amp * 0.35));
        }
        else if (state == State.BURNING) {
            double amp = (0.4 + burnProgress * 1.4) * SCALE;
            jitterX = (int) Math.round(Math.sin(flameTime * 2.4) * amp);
        }

        int drawX = baseDrawX + jitterX;
        int drawY = baseDrawY + jitterY;

        if (state == State.BURNING) {
            renderBurnGlowHalo(g, drawX + BARRICADE_WID / 2, drawY + BARRICADE_HEI / 2);
            renderTintedBarricade(g, drawX, drawY, computeBurnOverlayColor());
            renderProceduralFlames(g, drawX, drawY);
        }
        else {
            g.drawImage(trimmedSprite, drawX, drawY, BARRICADE_WID, BARRICADE_HEI, null);
            if (hitFlashTicks > 0) {
                int alpha = Math.min(200, (int) ((hitFlashTicks / 12.0f) * 190));
                renderTintedBarricade(g, drawX, drawY, new Color(255, 240, 210, alpha));
            }
            else if (health < maxHealth) {
                int damageAlpha = (maxHealth - health) * 38;
                renderTintedBarricade(g, drawX, drawY, new Color(18, 12, 10, Math.min(115, damageAlpha)));
            }
        }

        hitBoxRenderer(g, xLevelOffset, yLevelOffset, Color.ORANGE);
    }

    private Color computeBurnOverlayColor() {
        float p = (float) Math.max(0.0, Math.min(1.0, burnProgress));
        if (p < 0.55f) {
            int alpha = (int) (75 + p * 180);
            return new Color(255, (int) (135 - p * 85), 20, Math.min(200, alpha));
        }
        int alpha = (int) (150 + (p - 0.55f) * 180);
        return new Color(45, 18, 12, Math.min(220, alpha));
    }

    private void renderTintedBarricade(Graphics g, int drawX, int drawY, Color tint) {
        if (tintBuffer == null || tintBuffer.getWidth() != BARRICADE_WID || tintBuffer.getHeight() != BARRICADE_HEI) {
            tintBuffer = ImageUtils.createCompatibleImage(BARRICADE_WID, BARRICADE_HEI);
        }
        Graphics2D bG2d = tintBuffer.createGraphics();
        bG2d.setComposite(AlphaComposite.Clear);
        bG2d.fillRect(0, 0, BARRICADE_WID, BARRICADE_HEI);
        bG2d.setComposite(AlphaComposite.SrcOver);
        bG2d.drawImage(trimmedSprite, 0, 0, BARRICADE_WID, BARRICADE_HEI, null);
        bG2d.setComposite(AlphaComposite.SrcAtop);
        bG2d.setColor(tint);
        bG2d.fillRect(0, 0, BARRICADE_WID, BARRICADE_HEI);
        bG2d.dispose();

        g.drawImage(tintBuffer, drawX, drawY, BARRICADE_WID, BARRICADE_HEI, null);
    }

    private void renderBurnGlowHalo(Graphics g, int cx, int cy) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        double pulse = 0.85 + 0.15 * Math.sin(flameTime * 1.4);
        float strength = (float) Math.min(1.0, 0.35 + burnProgress * 0.65);
        int radius = Math.max(12, (int) (BARRICADE_HEI * 0.72 * pulse));
        int coreA = (int) (140 * strength);
        int midA = (int) (65 * strength);

        RadialGradientPaint paint = new RadialGradientPaint(
                new Point2D.Float(cx, cy), radius,
                new float[]{0.0f, 0.48f, 1.0f},
                new Color[]{new Color(255, 140, 25, coreA), new Color(235, 55, 10, midA), new Color(180, 25, 0, 0)}
        );
        g2d.setPaint(paint);
        g2d.fillOval(cx - radius, cy - radius, radius * 2, radius * 2);
        g2d.dispose();
    }

    private void renderProceduralFlames(Graphics g, int drawX, int drawY) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        double intensity = Math.min(1.0, 0.35 + burnProgress * 0.90);
        for (int i = 0; i < FLAME_TONGUE_COUNT; i++) {
            double threshold = (1.0 - flameNormY[i]) * 0.75;
            if (burnProgress + 0.25 < threshold) continue;

            double bx = drawX + flameNormX[i] * BARRICADE_WID;
            double by = drawY + flameNormY[i] * BARRICADE_HEI;
            double phase = flameTime + flamePhase[i];
            double sway = Math.sin(phase * 1.5) * (3.2 * SCALE);
            double stretch = 0.78 + 0.28 * Math.cos(phase * 1.9);

            double w = (9.0 * SCALE) * flameScale[i] * intensity;
            double h = (18.0 * SCALE) * flameScale[i] * stretch * intensity;

            drawFlameTear(g2d, bx, by, w * 1.15, h * 1.12, sway, new Color(220, 42, 10, 195));
            drawFlameTear(g2d, bx, by, w * 0.78, h * 0.80, sway * 0.7, new Color(255, 145, 22, 225));
            drawFlameTear(g2d, bx, by, w * 0.42, h * 0.48, sway * 0.4, new Color(255, 245, 155, 240));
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

    private void renderShatteringChunks(Graphics g, int baseDrawX, int baseDrawY) {
        float alpha = Math.max(0.0f, 1.0f - ((float) breakTimer / BREAK_DURATION_TICKS));
        if (alpha <= 0.02f) return;

        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
        int chunkDrawW = BARRICADE_WID / CHUNK_COLS;
        int chunkDrawH = BARRICADE_HEI / CHUNK_ROWS;

        for (int i = 0; i < CHUNK_COUNT; i++) {
            int col = i % CHUNK_COLS;
            int row = i / CHUNK_COLS;
            int cx = baseDrawX + col * chunkDrawW + (int) chunkOffsetX[i];
            int cy = baseDrawY + row * chunkDrawH + (int) chunkOffsetY[i];

            AffineTransform old = g2d.getTransform();
            g2d.translate(cx + chunkDrawW / 2.0, cy + chunkDrawH / 2.0);
            g2d.rotate(chunkAngle[i]);
            g2d.drawImage(cachedChunks[i], -chunkDrawW / 2, -chunkDrawH / 2, chunkDrawW, chunkDrawH, null);
            if (burnedCollapse) {
                g2d.setColor(new Color(255, 100, 15, (int) (alpha * 110)));
                g2d.fillOval(-chunkDrawW / 3, -chunkDrawH / 3, (chunkDrawW * 2) / 3, (chunkDrawH * 2) / 3);
            }
            g2d.setTransform(old);
        }
        g2d.dispose();
    }

    @Override
    public void configure(GameContext context) {
        setEffectManager(context.getEffectManager());
    }

    @Override
    public boolean blocksHorizontalMovement() {
        return isSolidActive();
    }

    @Override
    public boolean isStandableSurface() {
        return isSolidActive();
    }

    @Override
    public void onPlayerAttack(Rectangle2D.Double attackBox, int flipSign, GameContext context) {
        hitBySword(flipSign);
    }

    @Override
    public void onPlayerFlame(Rectangle2D.Double flameBox, GameContext context) {
        applyFlameTick();
    }

    @Override
    public void onProjectileHit(Projectile projectile, GameContext context) {
        if (isSolidActive() && projectile instanceof Fireball) {
            igniteByFireball();
            projectile.setAlive(false);
        }
    }

    @Override
    public String getPersistenceKey(String levelId) {
        return "BARRICADE_" + levelId + "_" + tileX + "_" + tileY;
    }

    @Override
    public void reset() {
        super.reset();
        this.health = maxHealth;
        this.state = State.INTACT;
        this.hitCooldown = 0;
        this.shakeTicks = 0;
        this.hitFlashTicks = 0;
        this.burnProgress = 0.0;
        this.breakTimer = 0;
        this.burnedCollapse = false;
    }

    public int getTileX() {
        return tileX;
    }

    public int getTileY() {
        return tileY;
    }

    @Override
    public void hitBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset, Color color) {
        renderHitBox(g, xLevelOffset, yLevelOffset, color);
    }

    @Override
    public void attackBoxRenderer(Graphics g, int xLevelOffset, int yLevelOffset) {

    }
}