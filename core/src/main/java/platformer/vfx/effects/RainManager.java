package platformer.vfx.effects;

import platformer.engine.core.GameContext;
import platformer.vfx.effects.particles.RainParticle;
import platformer.vfx.effects.weather.WeatherManager;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.util.Random;

import static platformer.shared.constants.Constants.GAME_HEIGHT;
import static platformer.shared.constants.Constants.GAME_WIDTH;
import static platformer.shared.constants.Constants.SCALE;

/**
 * Manages atmospheric rain, dry-wind gale ribbons, and Roric's scripted emerald storm overrides.
 */
public class RainManager {

    private static final int MAX_RAIN_PARTICLES = 420;
    private static final int MAX_GALE_STREAKS = 36;
    private static final int MAX_STORM_PETALS = 48;

    private static class WindGaleStreak {
        double x, y;
        double speedX, speedY;
        double length;
        double waveAmp;
        double wavePhase;
        float alpha;
        boolean emeraldTint;
    }

    private static class EmeraldRain {
        double x, y;
        double speedX, speedY;
        double phase, phaseSpeed;
        double size;
        double rotAngle, rotSpeed;
        float alpha;
        boolean isGoldSpark;
    }

    private GameContext context;

    private final RainParticle[] rainParticles;
    private final WindGaleStreak[] galeStreaks;
    private final EmeraldRain[] stormMotes;
    private final Random rand = new Random();

    private final Stroke thinRainStroke = new BasicStroke(1.0f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private final Stroke thickRainStroke = new BasicStroke(1.6f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private final Stroke galeStroke = new BasicStroke(2.2f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private final Stroke finaleRibbonOuter = new BasicStroke(3.6f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private final Stroke finaleRibbonCore = new BasicStroke(1.4f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    private boolean scriptedOverride = false;
    private boolean emeraldFinaleMode = false;
    private float finaleBlend = 0.0f;
    private double currentIntensity = 1.0;
    private double targetIntensity = 1.0;
    private double gustPhase = 0.0;

    private float weatherRain = 0.0f;
    private float weatherWind = 0.0f;

    public RainManager() {
        this.rainParticles = new RainParticle[MAX_RAIN_PARTICLES];
        for (int i = 0; i < rainParticles.length; i++) {
            rainParticles[i] = new RainParticle();
        }
        this.galeStreaks = new WindGaleStreak[MAX_GALE_STREAKS];
        for (int i = 0; i < galeStreaks.length; i++) {
            galeStreaks[i] = new WindGaleStreak();
            resetGaleStreak(galeStreaks[i], true);
        }
        this.stormMotes = new EmeraldRain[MAX_STORM_PETALS];
        for (int i = 0; i < stormMotes.length; i++) {
            stormMotes[i] = new EmeraldRain();
            resetStormMote(stormMotes[i], true);
        }
    }

    public void wire(GameContext context) {
        this.context = context;
    }

    private void resetGaleStreak(WindGaleStreak streak, boolean randomX) {
        streak.length = (75 + rand.nextInt(125)) * SCALE;
        streak.speedX = -(4.6 + rand.nextDouble() * 4.4) * SCALE;
        streak.speedY = (0.25 + rand.nextDouble() * 0.55) * SCALE;
        streak.waveAmp = (4.0 + rand.nextDouble() * 9.0) * SCALE;
        streak.wavePhase = rand.nextDouble() * Math.PI * 2.0;
        streak.x = randomX ? rand.nextInt(GAME_WIDTH) : GAME_WIDTH + streak.length + rand.nextInt(140);
        streak.y = rand.nextInt(Math.max(1, GAME_HEIGHT));
        streak.alpha = 0.16f + rand.nextFloat() * 0.28f;
        streak.emeraldTint = rand.nextDouble() < 0.72;
    }

    private void resetStormMote(EmeraldRain m, boolean randomX) {
        m.x = randomX ? rand.nextInt(GAME_WIDTH) : GAME_WIDTH + rand.nextInt((int) (140 * SCALE));
        m.y = rand.nextInt(Math.max(1, GAME_HEIGHT));
        m.speedX = -(3.2 + rand.nextDouble() * 4.2) * SCALE;
        m.speedY = (rand.nextDouble() - 0.55) * 1.1 * SCALE;
        m.phase = rand.nextDouble() * Math.PI * 2.0;
        m.phaseSpeed = 0.05 + rand.nextDouble() * 0.06;
        m.size = (2.2 + rand.nextDouble() * 3.8) * SCALE;
        m.rotAngle = rand.nextDouble() * Math.PI * 2.0;
        m.rotSpeed = (rand.nextBoolean() ? 1 : -1) * (0.06 + rand.nextDouble() * 0.10);
        m.alpha = 0.55f + rand.nextFloat() * 0.45f;
        m.isGoldSpark = rand.nextDouble() < 0.18;
    }

    public void update() {
        syncFromWeatherManager();

        boolean rainActive = isRainActive();
        boolean galesActive = isGaleActive();
        if (!rainActive && !galesActive && finaleBlend <= 0.01f) return;

        if (scriptedOverride) {
            currentIntensity += (targetIntensity - currentIntensity) * 0.015;
        }
        else {
            currentIntensity = 0.45 + weatherRain * 1.55;
        }

        if (emeraldFinaleMode) finaleBlend = Math.min(1.0f, finaleBlend + 0.008f);
        else finaleBlend = Math.max(0.0f, finaleBlend - 0.015f);

        gustPhase += 0.028;
        double windX = computeWindVelocityX();

        if (rainActive) {
            int activeCount = getActiveRainCount();
            for (int i = 0; i < activeCount; i++) {
                rainParticles[i].update(currentIntensity, windX);
            }
        }

        if (galesActive || finaleBlend > 0.02f) {
            int activeGales = emeraldFinaleMode ? MAX_GALE_STREAKS : getActiveGaleCount();
            double speedMult = scriptedOverride ? (0.75 + currentIntensity * 0.35) * (1.0 + finaleBlend * 0.30) : (0.60 + weatherWind * 0.75);
            for (int i = 0; i < activeGales; i++) {
                WindGaleStreak s = galeStreaks[i];
                s.x += s.speedX * speedMult;
                s.y += s.speedY * speedMult;
                s.wavePhase += 0.05;
                if (s.x + s.length < -40 || s.y > GAME_HEIGHT + 40) {
                    resetGaleStreak(s, false);
                }
            }
        }

        if (finaleBlend > 0.02f) {
            for (EmeraldRain m : stormMotes) {
                m.phase += m.phaseSpeed;
                m.rotAngle += m.rotSpeed;
                m.x += m.speedX * (0.85 + 0.35 * finaleBlend);
                m.y += m.speedY + Math.sin(m.phase) * (0.85 * SCALE);
                if (m.x < -30 * SCALE || m.y < -30 * SCALE || m.y > GAME_HEIGHT + 30 * SCALE) {
                    resetStormMote(m, false);
                }
            }
        }
    }

    private void syncFromWeatherManager() {
        if (scriptedOverride) return;
        WeatherManager wm = (context != null) ? context.getWeatherManager() : null;
        if (wm == null) {
            weatherRain = 0.0f;
            weatherWind = 0.0f;
            return;
        }
        weatherRain = wm.getRainIntensity();
        weatherWind = wm.getWindIntensity();
    }

    public void render(Graphics g) {
        boolean rainActive = isRainActive();
        boolean galesActive = isGaleActive();
        if (!rainActive && !galesActive && finaleBlend <= 0.01f) return;

        Graphics2D g2d = (Graphics2D) g.create();

        if (rainActive) {
            double windX = computeWindVelocityX();
            int activeCount = getActiveRainCount();
            float rainAlpha = scriptedOverride ? 1.0f : Math.min(1.0f, weatherRain * 2.4f);
            boolean useEmeraldTint = scriptedOverride && currentIntensity >= 1.8;

            if (rainAlpha < 0.99f) {
                g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0.02f, rainAlpha)));
            }

            g2d.setStroke(thinRainStroke);
            for (int i = 0; i < activeCount; i++) {
                if (!rainParticles[i].isForeground()) {
                    rainParticles[i].render(g2d, currentIntensity, windX, useEmeraldTint);
                }
            }

            g2d.setStroke(thickRainStroke);
            for (int i = 0; i < activeCount; i++) {
                if (rainParticles[i].isForeground()) {
                    rainParticles[i].render(g2d, currentIntensity, windX, useEmeraldTint);
                }
            }

            g2d.setComposite(AlphaComposite.SrcOver);
        }

        if (galesActive || finaleBlend > 0.02f) renderGaleStreaks(g2d);
        if (finaleBlend > 0.02f) renderEmeraldRain(g2d);

        g2d.dispose();
    }

    private void renderGaleStreaks(Graphics2D g2d) {
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        float intensityFactor;
        if (scriptedOverride) {
            intensityFactor = (float) Math.min(1.0, Math.max(finaleBlend, (currentIntensity - 1.25) / 1.4));
        }
        else intensityFactor = Math.max(0.0f, Math.min(0.62f, (weatherWind - 0.42f) * 0.95f));

        int activeGales = emeraldFinaleMode ? MAX_GALE_STREAKS : getActiveGaleCount();

        for (int i = 0; i < activeGales; i++) {
            WindGaleStreak s = galeStreaks[i];
            int alpha = Math.max(0, Math.min(255, (int) (s.alpha * intensityFactor * (255 + finaleBlend * 110))));
            if (alpha <= 4) continue;

            if (finaleBlend > 0.05f && (i % 2 == 0)) {
                double x0 = s.x;
                double y0 = s.y;
                double x1 = s.x + s.length * 0.35;
                double y1 = s.y - s.length * 0.04 + Math.sin(s.wavePhase) * s.waveAmp;
                double x2 = s.x + s.length * 0.70;
                double y2 = s.y - s.length * 0.08 - Math.sin(s.wavePhase + 1.4) * s.waveAmp;
                double x3 = s.x + s.length;
                double y3 = s.y - s.length * 0.10;

                Path2D.Double ribbon = new Path2D.Double();
                ribbon.moveTo(x0, y0);
                ribbon.curveTo(x1, y1, x2, y2, x3, y3);

                g2d.setStroke(finaleRibbonOuter);
                g2d.setColor(new Color(45, 235, 145, Math.min(200, alpha)));
                g2d.draw(ribbon);

                g2d.setStroke(finaleRibbonCore);
                g2d.setColor(new Color(225, 255, 235, Math.min(235, (int) (alpha * 1.15f))));
                g2d.draw(ribbon);
            }
            else {
                g2d.setStroke(galeStroke);
                if (scriptedOverride && (s.emeraldTint || finaleBlend > 0.2f)) {
                    g2d.setColor(new Color(95, 255, 180, alpha));
                }
                else {
                    g2d.setColor(new Color(220, 240, 250, alpha));
                }
                int endX = (int) (s.x + s.length);
                int endY = (int) (s.y - s.length * 0.10);
                g2d.drawLine((int) s.x, (int) s.y, endX, endY);
            }
        }
    }

    private void renderEmeraldRain(Graphics2D g2d) {
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        for (EmeraldRain m : stormMotes) {
            int alpha = Math.max(0, Math.min(255, (int) (m.alpha * finaleBlend * 240)));
            if (alpha <= 6) continue;

            AffineTransform old = g2d.getTransform();
            g2d.translate(m.x, m.y);
            g2d.rotate(m.rotAngle);

            if (m.isGoldSpark) {
                int r = Math.max(2, (int) (m.size * 0.65));
                g2d.setColor(new Color(255, 215, 70, alpha / 2));
                g2d.fillOval(-r * 2, -r * 2, r * 4, r * 4);
                g2d.setColor(new Color(255, 250, 210, alpha));
                g2d.fillOval(-r, -r, r * 2, r * 2);
            }
            else {
                int lw = Math.max(4, (int) (m.size * 2.0));
                int lh = Math.max(2, (int) (m.size * 0.85));
                g2d.setColor(new Color(55, 240, 150, alpha / 2));
                g2d.fillOval(-lw / 2 - 2, -lh / 2 - 2, lw + 4, lh + 4);
                g2d.setColor(new Color(145, 255, 195, alpha));
                g2d.fillOval(-lw / 2, -lh / 2, lw, lh);
                g2d.setColor(new Color(235, 255, 245, alpha));
                g2d.fillOval(-lw / 4, -lh / 4, lw / 2, lh / 2);
            }
            g2d.setTransform(old);
        }
    }

    private boolean isRainActive() {
        return scriptedOverride || weatherRain > 0.015f;
    }

    private boolean isGaleActive() {
        if (scriptedOverride) return currentIntensity > 1.25;
        return weatherWind > 0.45f;
    }

    private double computeWindVelocityX() {
        if (scriptedOverride) {
            double baseSlant = -1.1 * SCALE;
            double stormWind = -Math.max(0.0, currentIntensity - 0.8) * (2.6 * SCALE);
            double gust = Math.sin(gustPhase) * (0.45 * SCALE * currentIntensity);
            return baseSlant + stormWind + gust;
        }
        double baseSlant = -0.35 * SCALE;
        double windPush = -weatherWind * (3.6 * SCALE);
        double gust = Math.sin(gustPhase) * (0.40 * SCALE * (0.35 + weatherWind));
        return baseSlant + windPush + gust;
    }

    private int getActiveRainCount() {
        if (scriptedOverride) {
            double norm = Math.max(0.4, Math.min(1.0, 0.45 + (currentIntensity * 0.22)));
            return Math.min(MAX_RAIN_PARTICLES, (int) (MAX_RAIN_PARTICLES * norm));
        }
        double norm = Math.max(0.08, Math.min(1.0, weatherRain));
        return Math.min(MAX_RAIN_PARTICLES, (int) Math.round(MAX_RAIN_PARTICLES * norm));
    }

    private int getActiveGaleCount() {
        if (scriptedOverride) {
            double norm = Math.max(0.0, Math.min(1.0, (currentIntensity - 1.25) / 1.6));
            return Math.min(MAX_GALE_STREAKS, (int) (MAX_GALE_STREAKS * norm));
        }
        double norm = Math.max(0.0, Math.min(1.0, (weatherWind - 0.45) / 0.55));
        return Math.min(MAX_GALE_STREAKS, (int) Math.round(MAX_GALE_STREAKS * 0.65 * norm));
    }

    public void setEmeraldFinaleMode(boolean active) {
        this.emeraldFinaleMode = active;
    }

    public void setStormIntensity(double intensity) {
        this.targetIntensity = Math.max(0.5, Math.min(3.0, intensity));
    }

    public double getStormIntensity() {
        return currentIntensity;
    }

    /**
     * Enables scripted boss-arena rain override (bypasses outdoor WeatherManager).
     */
    public void startRaining() {
        scriptedOverride = true;
    }

    /**
     * Releases scripted boss-arena rain override and returns control to WeatherManager.
     */
    public void stopRaining() {
        scriptedOverride = false;
        emeraldFinaleMode = false;
        finaleBlend = 0.0f;
    }

    public void reset() {
        scriptedOverride = false;
        emeraldFinaleMode = false;
        finaleBlend = 0.0f;
        currentIntensity = 1.0;
        targetIntensity = 1.0;
        weatherRain = 0.0f;
        weatherWind = 0.0f;
    }
}