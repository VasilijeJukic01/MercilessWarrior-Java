package platformer.vfx.effects.combat;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Path2D;

import static platformer.shared.constants.Constants.SCALE;

/**
 * Procedural dark-fantasy melee visual effects including escalating 3-hit sword slash arcs,
 * directional through-cut impact gouges, metallic block clangs, and kill-confirm bursts.
 */
public class CombatSlashEffect {

    public enum Type {
        SWING_ARC,
        IMPACT_GOUGE,
        BLOCK_CLANG,
        KILL_BURST
    }

    private static final Color STEEL_OUTER = new Color(55, 225, 240);
    private static final Color STEEL_INNER = new Color(195, 250, 255);
    private static final Color FINISHER_OUTER = new Color(255, 70, 55);
    private static final Color FINISHER_MID = new Color(255, 195, 75);
    private static final Color FIRE_OUTER = new Color(255, 75, 20);
    private static final Color FIRE_MID = new Color(255, 185, 45);
    private static final Color CRIT_GOLD = new Color(255, 210, 65);
    private static final Color CLANG_STEEL = new Color(255, 220, 130);

    private final Type type;
    private final double worldX, worldY;
    private final int flipSign;
    private final int comboIndex;
    private final boolean empowered;
    private final double angleRad;
    private final int maxTicks;

    private int tick = 0;
    private boolean active = true;

    private CombatSlashEffect(Type type, double worldX, double worldY, int flipSign, int comboIndex, boolean empowered, double angleRad, int maxTicks) {
        this.type = type;
        this.worldX = worldX;
        this.worldY = worldY;
        this.flipSign = (flipSign == 0) ? 1 : flipSign;
        this.comboIndex = comboIndex;
        this.empowered = empowered;
        this.angleRad = angleRad;
        this.maxTicks = Math.max(1, maxTicks);
    }

    /**
     * Creates a procedural sword swing smear matching the current combo step and transform state.
     */
    public static CombatSlashEffect createSwingArc(double worldX, double worldY, int flipSign, int comboIndex, boolean transformed) {
        int duration = (comboIndex >= 2) ? 19 : 14;
        return new CombatSlashEffect(Type.SWING_ARC, worldX, worldY, flipSign, comboIndex, transformed, 0.0, duration);
    }

    /**
     * Creates a razor-sharp diagonal through-cut slash mark across a struck enemy.
     */
    public static CombatSlashEffect createImpactGouge(double worldX, double worldY, int flipSign, int comboIndex, boolean heavyOrCrit) {
        double baseDeg = switch (comboIndex) {
            case 1 -> 26.0;
            case 2 -> -18.0;
            default -> -34.0;
        };
        double angle = Math.toRadians(baseDeg * flipSign);
        int duration = heavyOrCrit ? 18 : 13;
        return new CombatSlashEffect(Type.IMPACT_GOUGE, worldX, worldY, flipSign, comboIndex, heavyOrCrit, angle, duration);
    }

    /**
     * Creates a metallic deflection flare and recoil arc when an enemy blocks a sword strike.
     */
    public static CombatSlashEffect createBlockClang(double worldX, double worldY, int flipSign) {
        return new CombatSlashEffect(Type.BLOCK_CLANG, worldX, worldY, flipSign, 0, false, 0.0, 16);
    }

    /**
     * Creates a dramatic cross-slash execution flare when an enemy takes a lethal blow.
     */
    public static CombatSlashEffect createKillBurst(double worldX, double worldY, int flipSign) {
        return new CombatSlashEffect(Type.KILL_BURST, worldX, worldY, flipSign, 2, true, Math.toRadians(-24.0 * flipSign), 22);
    }

    public void update() {
        if (!active) return;
        tick++;
        if (tick >= maxTicks) {
            active = false;
        }
    }

    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (!active) return;

        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        double sx = worldX - xLevelOffset;
        double sy = worldY - yLevelOffset;

        switch (type) {
            case SWING_ARC -> renderSwingArc(g2d, sx, sy);
            case IMPACT_GOUGE -> renderImpactGouge(g2d, sx, sy);
            case BLOCK_CLANG -> renderBlockClang(g2d, sx, sy);
            case KILL_BURST -> renderKillBurst(g2d, sx, sy);
        }

        g2d.dispose();
    }

    private void renderSwingArc(Graphics2D g2d, double sx, double sy) {
        double t = (double) tick / maxTicks;
        double headProgress = Math.min(1.0, t / 0.30);
        double tailProgress = Math.max(0.0, (t - 0.16) / 0.84);
        double easedHead = 1.0 - Math.pow(1.0 - headProgress, 3);
        double easedTail = tailProgress * tailProgress;

        if (easedHead - easedTail <= 0.02) return;

        float fade = (float) Math.max(0.0, 1.0 - Math.pow(t, 1.8));
        boolean isFinisher = (comboIndex >= 2);
        boolean upwardSweep = (comboIndex == 1);

        double rx = (isFinisher ? 44.0 : (upwardSweep ? 37.0 : 34.0)) * SCALE;
        double ry = (isFinisher ? 34.0 : 28.0) * SCALE;
        double baseThickness = (isFinisher ? 11.5 : (upwardSweep ? 7.8 : 6.8)) * SCALE;

        double startDeg = upwardSweep ? 72.0 : -78.0;
        double endDeg = upwardSweep ? -78.0 : 72.0;

        double sweepTail = startDeg + (endDeg - startDeg) * easedTail;
        double sweepHead = startDeg + (endDeg - startDeg) * easedHead;

        Color outerCol;
        Color midCol;
        if (empowered) {
            outerCol = FIRE_OUTER;
            midCol = FIRE_MID;
        }
        else if (isFinisher) {
            outerCol = FINISHER_OUTER;
            midCol = FINISHER_MID;
        }
        else {
            outerCol = STEEL_OUTER;
            midCol = STEEL_INNER;
        }

        AffineTransform old = g2d.getTransform();
        g2d.translate(sx, sy);
        g2d.scale(flipSign, 1.0);

        Path2D.Double outerCrescent = buildTaperedCrescent(rx, ry, baseThickness * 1.35, sweepTail, sweepHead);
        g2d.setColor(withAlpha(outerCol, (int) (135 * fade)));
        g2d.fill(outerCrescent);

        Path2D.Double midCrescent = buildTaperedCrescent(rx * 1.01, ry * 1.01, baseThickness * 0.82, sweepTail, sweepHead);
        g2d.setColor(withAlpha(midCol, (int) (215 * fade)));
        g2d.fill(midCrescent);

        Path2D.Double coreCrescent = buildTaperedCrescent(rx * 1.02, ry * 1.02, baseThickness * 0.36, sweepTail, sweepHead);
        g2d.setColor(new Color(255, 255, 255, Math.min(255, (int) (245 * fade))));
        g2d.fill(coreCrescent);

        g2d.setTransform(old);
    }

    private Path2D.Double buildTaperedCrescent(double rx, double ry, double maxThick, double degStart, double degEnd) {
        int segments = 14;
        double[] ox = new double[segments + 1];
        double[] oy = new double[segments + 1];
        double[] ix = new double[segments + 1];
        double[] iy = new double[segments + 1];

        for (int i = 0; i <= segments; i++) {
            double frac = (double) i / segments;
            double rad = Math.toRadians(degStart + (degEnd - degStart) * frac);
            double cos = Math.cos(rad);
            double sin = Math.sin(rad);

            double taper = Math.sin(Math.pow(frac, 0.72) * Math.PI);
            double thick = maxThick * taper;

            ox[i] = cos * (rx + thick * 0.35);
            oy[i] = sin * (ry + thick * 0.35);
            ix[i] = cos * Math.max(4.0, rx - thick * 0.85);
            iy[i] = sin * Math.max(4.0, ry - thick * 0.85);
        }

        Path2D.Double path = new Path2D.Double();
        path.moveTo(ox[0], oy[0]);
        for (int i = 1; i <= segments; i++) {
            path.lineTo(ox[i], oy[i]);
        }
        for (int i = segments; i >= 0; i--) {
            path.lineTo(ix[i], iy[i]);
        }
        path.closePath();
        return path;
    }

    private void renderImpactGouge(Graphics2D g2d, double sx, double sy) {
        double t = (double) tick / maxTicks;
        double expand = 1.0 - Math.pow(1.0 - Math.min(1.0, t * 2.4), 3);
        float life = (float) Math.max(0.0, 1.0 - t);

        double len = (empowered ? 44.0 : 28.0) * SCALE * (0.45 + 0.65 * expand);
        double thick = (empowered ? 4.4 : 2.8) * SCALE * Math.pow(life, 0.75);
        Color glowCol = empowered ? CRIT_GOLD : STEEL_OUTER;

        AffineTransform old = g2d.getTransform();
        g2d.translate(sx, sy);

        drawRazorBlade(g2d, angleRad, len, thick, glowCol, life);
        if (empowered) {
            drawRazorBlade(g2d, angleRad + Math.toRadians(68.0), len * 0.62, thick * 0.75, FINISHER_OUTER, life * 0.85f);
        }

        if (t < 0.55) {
            float starLife = (float) (1.0 - t / 0.55);
            double arm = (empowered ? 18.0 : 11.5) * SCALE * starLife;
            double core = Math.max(1.2, 2.4 * SCALE * starLife);
            Path2D.Double star = buildFourPointStar(arm, core);
            g2d.setColor(withAlpha(glowCol, (int) (200 * starLife)));
            g2d.fill(star);
            g2d.setColor(new Color(255, 255, 255, (int) (255 * starLife)));
            g2d.fill(buildFourPointStar(arm * 0.65, core * 0.65));
        }

        g2d.setTransform(old);
    }

    private void renderBlockClang(Graphics2D g2d, double sx, double sy) {
        double t = (double) tick / maxTicks;
        float life = (float) Math.max(0.0, 1.0 - t);

        AffineTransform old = g2d.getTransform();
        g2d.translate(sx, sy);

        double arcR = (10.0 + t * 20.0) * SCALE;
        double startAngle = (flipSign == 1) ? 120.0 : -60.0;
        Arc2D.Double bounceArc = new Arc2D.Double(-arcR, -arcR, arcR * 2.0, arcR * 2.0, startAngle, 120.0, Arc2D.OPEN);
        g2d.setColor(withAlpha(CLANG_STEEL, (int) (185 * life)));
        g2d.setStroke(new BasicStroke((2.8f * life + 0.8f) * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2d.draw(bounceArc);

        g2d.setColor(new Color(255, 255, 245, (int) (240 * life)));
        g2d.setStroke(new BasicStroke((1.2f * life + 0.5f) * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2d.draw(bounceArc);

        g2d.rotate(Math.toRadians(18.0 + t * 24.0) * flipSign);
        double arm = (22.0 * Math.sin(life * Math.PI * 0.7) + 4.0) * SCALE;
        double core = Math.max(1.4, 3.2 * life * SCALE);
        g2d.setColor(withAlpha(CLANG_STEEL, (int) (210 * life)));
        g2d.fill(buildFourPointStar(arm, core * 1.25));
        g2d.setColor(new Color(255, 255, 255, (int) (255 * life)));
        g2d.fill(buildFourPointStar(arm * 0.72, core * 0.7));

        g2d.setTransform(old);
    }

    private void renderKillBurst(Graphics2D g2d, double sx, double sy) {
        double t = (double) tick / maxTicks;
        double expand = 1.0 - Math.pow(1.0 - Math.min(1.0, t * 2.0), 3);
        float life = (float) Math.max(0.0, 1.0 - t);

        AffineTransform old = g2d.getTransform();
        g2d.translate(sx, sy);

        double mainLen = (54.0 * expand + 16.0) * SCALE;
        double mainThick = 5.2 * SCALE * life;
        drawRazorBlade(g2d, angleRad, mainLen, mainThick, FINISHER_OUTER, life);
        drawRazorBlade(g2d, angleRad + Math.toRadians(82.0), mainLen * 0.58, mainThick * 0.72, CRIT_GOLD, life * 0.9f);

        double ringR = (10.0 + expand * 34.0) * SCALE;
        g2d.setColor(withAlpha(FINISHER_OUTER, (int) (145 * life)));
        g2d.setStroke(new BasicStroke((2.4f * life + 0.6f) * SCALE));
        g2d.drawOval((int) -ringR, (int) -ringR, (int) (ringR * 2.0), (int) (ringR * 2.0));

        g2d.setTransform(old);
    }

    private void drawRazorBlade(Graphics2D g2d, double angle, double halfLen, double halfThick, Color outerColor, float life) {
        if (halfThick < 0.4) return;
        AffineTransform old = g2d.getTransform();
        g2d.rotate(angle);

        Path2D.Double outer = new Path2D.Double();
        outer.moveTo(-halfLen, 0);
        outer.quadTo(0, -halfThick * 1.45, halfLen, 0);
        outer.quadTo(0, halfThick * 1.45, -halfLen, 0);
        outer.closePath();
        g2d.setColor(withAlpha(outerColor, (int) (205 * life)));
        g2d.fill(outer);

        Path2D.Double core = new Path2D.Double();
        core.moveTo(-halfLen * 0.85, 0);
        core.quadTo(0, -halfThick * 0.52, halfLen * 0.85, 0);
        core.quadTo(0, halfThick * 0.52, -halfLen * 0.85, 0);
        core.closePath();
        g2d.setColor(new Color(255, 255, 255, Math.min(255, (int) (255 * life))));
        g2d.fill(core);

        g2d.setTransform(old);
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

    private Color withAlpha(Color base, int alpha) {
        int clamped = Math.max(0, Math.min(255, alpha));
        return new Color(base.getRed(), base.getGreen(), base.getBlue(), clamped);
    }

    public boolean isActive() {
        return active;
    }
}