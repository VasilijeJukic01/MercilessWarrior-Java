package platformer.vfx.effects.weather;

import platformer.engine.core.GameClock;
import platformer.engine.core.GameContext;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.WeatherChangedEvent;
import platformer.vfx.effects.TimeCycleManager;
import platformer.world.levels.BiomeManager;
import platformer.world.levels.info.RoomData;

import java.awt.*;
import java.util.EnumMap;
import java.util.Map;
import java.util.Random;

/**
 * Central atmospheric weather controller that manages daily weather schedules,
 * smooth channel crossfades, biome/room overrides, ambient storm lightning, ceiling rain drips, and fog rendering.
 */
public class WeatherManager {

    private static final int MIN_WEATHER_DURATION_TICKS = GameClock.TICKS_PER_SECOND * 135;
    private static final int MAX_WEATHER_DURATION_TICKS = GameClock.TICKS_PER_SECOND * 270;
    private static final float CHANNEL_BLEND_PER_TICK = 0.00075f;
    private static final Color AMBIENT_LIGHTNING_COLOR = new Color(185, 225, 255);

    private GameContext context;
    private final FogRenderer fogRenderer = new FogRenderer();
    private final CeilingDripRenderer ceilingDripRenderer = new CeilingDripRenderer();
    private final Random rand = new Random();

    private WeatherType currentWeather = WeatherType.SUNNY;
    private WeatherType forcedOverride = null;
    private boolean outdoorWeatherSuppressed = false;

    private float rainIntensity = 0.0f;
    private float windIntensity = 0.12f;
    private float fogDensity = 0.0f;
    private float cloudCover = 0.0f;

    private int remainingWeatherTicks = MIN_WEATHER_DURATION_TICKS;
    private int lightningCooldownTicks = 1600;

    public WeatherManager() {
        resetDurationTimer();
    }

    public void wire(GameContext context) {
        this.context = context;
    }

    /**
     * Advances the outdoor weather schedule, interpolates atmospheric channels, updates fog drift
     * and ceiling drips, and triggers occasional distant lightning during outdoor storms.
     */
    public void update() {
        if (context == null) return;

        if (!outdoorWeatherSuppressed && forcedOverride == null) {
            if (--remainingWeatherTicks <= 0) {
                transitionToNextWeather();
            }
        }

        WeatherType target = getActiveTargetWeather();
        float targetRain = outdoorWeatherSuppressed ? 0.0f : target.getRainIntensity();
        float targetWind = outdoorWeatherSuppressed ? 0.0f : target.getWindIntensity();
        float targetFog = outdoorWeatherSuppressed ? 0.0f : target.getFogDensity();
        float targetCloud = outdoorWeatherSuppressed ? 0.0f : target.getCloudCover();

        rainIntensity = approach(rainIntensity, targetRain, CHANNEL_BLEND_PER_TICK);
        windIntensity = approach(windIntensity, targetWind, CHANNEL_BLEND_PER_TICK);
        fogDensity = approach(fogDensity, targetFog, CHANNEL_BLEND_PER_TICK);
        cloudCover = approach(cloudCover, targetCloud, CHANNEL_BLEND_PER_TICK);

        if (!outdoorWeatherSuppressed) {
            ceilingDripRenderer.update(rainIntensity, windIntensity);
            fogRenderer.update(windIntensity);
            updateAmbientStormLightning(target);
        }
    }

    /**
     * Renders the distant atmospheric mist layer behind level terrain and decorations.
     */
    public void renderBackground(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (outdoorWeatherSuppressed) return;
        float bgDensity = getBackgroundMistDensity();
        if (bgDensity > 0.01f) {
            fogRenderer.renderBackground(g, xLevelOffset, yLevelOffset, bgDensity);
        }
    }

    /**
     * Renders ceiling rain drips and foreground fog layers in front of terrain and decorations.
     */
    public void renderForeground(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (outdoorWeatherSuppressed) return;
        ceilingDripRenderer.render(g, xLevelOffset, yLevelOffset);
        float effectiveFog = getEffectiveFogDensity();
        if (effectiveFog > 0.01f) {
            fogRenderer.renderForeground(g, xLevelOffset, yLevelOffset, effectiveFog);
        }
    }

    /**
     * Returns mist density for the far background pass, maintaining a subtle living valley haze
     * even in clear outdoor weather and thickening during dawn mist, rain, or fog.
     */
    public float getBackgroundMistDensity() {
        if (outdoorWeatherSuppressed) return 0.0f;
        float ambientDepthHaze = 0.55f;
        return Math.max(ambientDepthHaze, getEffectiveFogDensity());
    }

    /**
     * Synchronizes suppression, ceiling drip anchors, and room-level forced weather overrides on room entry.
     */
    public void onRoomChanged(RoomData roomData, boolean isInterior, boolean isArena) {
        boolean wasSuppressed = this.outdoorWeatherSuppressed;
        WeatherType previousForced = this.forcedOverride;

        this.forcedOverride = (isInterior || isArena) ? null : BiomeManager.getInstance().resolveForcedWeather(roomData);
        boolean dynamicAllowed = !isInterior && !isArena && BiomeManager.getInstance().isDynamicWeatherEnabled(roomData);
        this.outdoorWeatherSuppressed = !dynamicAllowed && this.forcedOverride == null;

        ceilingDripRenderer.rebuildForLevel(context);

        if (wasSuppressed != this.outdoorWeatherSuppressed || previousForced != this.forcedOverride) {
            snapToTarget();
        }
        else {
            ceilingDripRenderer.snapWetness(getRainIntensity());
        }
    }

    /**
     * Rolls fresh weather after resting at a Save Totem and snaps channels immediately.
     */
    public void onTimeRested() {
        if (!outdoorWeatherSuppressed && forcedOverride == null) {
            transitionToNextWeather();
        }
        snapToTarget();
    }

    /**
     * Immediately snaps all interpolated atmospheric channels and ceiling wetness to the active weather targets.
     */
    public void snapToTarget() {
        if (outdoorWeatherSuppressed) {
            rainIntensity = 0.0f;
            windIntensity = 0.0f;
            fogDensity = 0.0f;
            cloudCover = 0.0f;
            ceilingDripRenderer.snapWetness(0.0f);
            return;
        }
        WeatherType target = getActiveTargetWeather();
        rainIntensity = target.getRainIntensity();
        windIntensity = target.getWindIntensity();
        fogDensity = target.getFogDensity();
        cloudCover = target.getCloudCover();
        ceilingDripRenderer.snapWetness(rainIntensity);
    }

    /**
     * Manually sets the active outdoor weather state (useful for scripted events or debug tools).
     */
    public void setWeather(WeatherType weather, boolean instant) {
        if (weather == null) return;
        WeatherType previous = this.currentWeather;
        this.currentWeather = weather;
        resetDurationTimer();
        if (instant) {
            snapToTarget();
        }
        if (previous != weather) {
            EventBus.getInstance().publish(new WeatherChangedEvent(previous, weather));
        }
    }

    /**
     * Cycles to the next {@link WeatherType} in declaration order for quick in-game testing.
     */
    public void cycleWeather() {
        WeatherType[] values = WeatherType.values();
        WeatherType next = values[(currentWeather.ordinal() + 1) % values.length];
        setWeather(next, false);
        Logger.getInstance().notify("Weather switched to: " + next.name(), Message.INFORMATION);
    }

    private void transitionToNextWeather() {
        WeatherType previous = this.currentWeather;
        WeatherType next = rollWeightedWeather(previous);
        this.currentWeather = next;
        resetDurationTimer();

        if (previous != next) {
            EventBus.getInstance().publish(new WeatherChangedEvent(previous, next));
            Logger.getInstance().notify("Weather transitioning: " + previous.name() + " -> " + next.name(), Message.INFORMATION);
        }
    }

    private WeatherType rollWeightedWeather(WeatherType previous) {
        RoomData roomData = (context.getLevelManager() != null) ? context.getLevelManager().getCurrentRoomData() : null;
        Map<String, Double> configured = BiomeManager.getInstance().resolveWeatherWeights(roomData);
        TimeCycleManager tm = context.getTimeCycleManager();

        Map<WeatherType, Double> weights = new EnumMap<>(WeatherType.class);
        double totalWeight = 0.0;

        for (WeatherType type : WeatherType.values()) {
            double base = configured.getOrDefault(type.name(), getDefaultWeight(type));
            if (base <= 0.0) continue;

            double adjusted = base * getTimeOfDayMultiplier(type, tm);
            if (type == previous) {
                adjusted *= 0.25;
            }
            weights.put(type, adjusted);
            totalWeight += adjusted;
        }

        if (totalWeight <= 0.0) return WeatherType.SUNNY;

        double roll = rand.nextDouble() * totalWeight;
        double cumulative = 0.0;
        for (Map.Entry<WeatherType, Double> entry : weights.entrySet()) {
            cumulative += entry.getValue();
            if (roll <= cumulative) {
                return entry.getKey();
            }
        }
        return WeatherType.SUNNY;
    }

    private double getDefaultWeight(WeatherType type) {
        return switch (type) {
            case SUNNY -> 34.0;
            case WINDY -> 18.0;
            case FOGGY -> 18.0;
            case LIGHT_RAIN -> 16.0;
            case HEAVY_RAIN -> 9.0;
            case STORM -> 5.0;
        };
    }

    private double getTimeOfDayMultiplier(WeatherType type, TimeCycleManager tm) {
        if (tm == null) return 1.0;
        if (tm.isDawn() || tm.isDusk()) {
            return switch (type) {
                case FOGGY -> 1.85;
                case LIGHT_RAIN -> 1.20;
                case SUNNY -> 0.85;
                default -> 1.0;
            };
        }
        else if (tm.isDay()) {
            return switch (type) {
                case SUNNY -> 1.35;
                case WINDY -> 1.20;
                case FOGGY -> 0.70;
                default -> 1.0;
            };
        }
        else {
            return switch (type) {
                case FOGGY -> 1.35;
                case STORM -> 1.25;
                case HEAVY_RAIN -> 1.15;
                case SUNNY -> 0.80;
                default -> 1.0;
            };
        }
    }

    private void updateAmbientStormLightning(WeatherType activeTarget) {
        if (!activeTarget.isLightning() || rainIntensity < 0.82f) {
            lightningCooldownTicks = Math.min(lightningCooldownTicks, 600);
            return;
        }
        if (context.getGameState() != null && context.getGameState().isDarkPhase()) return;
        if (context.getCutsceneManager() != null && context.getCutsceneManager().isActive()) return;
        if (context.getCombatSequenceManager() != null && context.getCombatSequenceManager().hasActiveSequence()) return;

        if (--lightningCooldownTicks <= 0) {
            lightningCooldownTicks = 1200 + rand.nextInt(1800);
            boolean doubleFlash = rand.nextDouble() < 0.35;
            if (context.getScreenEffectsManager() != null) {
                context.getScreenEffectsManager().triggerLightningStrobe(AMBIENT_LIGHTNING_COLOR, 90, doubleFlash);
                context.getScreenEffectsManager().triggerShake(8, 2.2);
            }
            if (context.getLightManager() != null) {
                context.getLightManager().setCurrentAmbientAlpha(25);
            }
        }
    }

    private float computeMorningMistFactor(TimeCycleManager tm) {
        if (tm == null || forcedOverride == WeatherType.SUNNY) return 0.0f;
        double t = tm.getGameTimeNormalized();
        if (t >= 0.04 && t < TimeCycleManager.DAWN_START) {
            double progress = (t - 0.04) / (TimeCycleManager.DAWN_START - 0.04);
            return (float) ((1.0 - Math.cos(progress * Math.PI)) * 0.5);
        }
        else if (t >= TimeCycleManager.DAWN_START && t <= 0.24) {
            return 1.0f;
        }
        else if (t > 0.24 && t < 0.35) {
            double progress = (t - 0.24) / (0.35 - 0.24);
            return 1.0f - (float) ((1.0 - Math.cos(progress * Math.PI)) * 0.5);
        }
        return 0.0f;
    }

    private float approach(float current, float target, float maxDelta) {
        if (current < target) return Math.min(target, current + maxDelta);
        if (current > target) return Math.max(target, current - maxDelta);
        return target;
    }

    private void resetDurationTimer() {
        remainingWeatherTicks = MIN_WEATHER_DURATION_TICKS + rand.nextInt(MAX_WEATHER_DURATION_TICKS - MIN_WEATHER_DURATION_TICKS + 1);
    }

    /**
     * Returns effective fog density combining dynamic weather fog with subtle natural dawn mist.
     */
    public float getEffectiveFogDensity() {
        if (outdoorWeatherSuppressed) return 0.0f;
        TimeCycleManager tm = (context != null) ? context.getTimeCycleManager() : null;
        float dawnMist = computeMorningMistFactor(tm) * 0.65f;
        return Math.max(fogDensity, dawnMist);
    }

    public WeatherType getActiveTargetWeather() {
        return forcedOverride != null ? forcedOverride : currentWeather;
    }

    public WeatherType getCurrentWeather() {
        return currentWeather;
    }

    public float getRainIntensity() {
        return outdoorWeatherSuppressed ? 0.0f : rainIntensity;
    }

    public float getWindIntensity() {
        return outdoorWeatherSuppressed ? 0.0f : windIntensity;
    }

    public float getFogDensity() {
        return outdoorWeatherSuppressed ? 0.0f : fogDensity;
    }

    public float getCloudCover() {
        return outdoorWeatherSuppressed ? 0.0f : cloudCover;
    }

    public boolean isOutdoorWeatherSuppressed() {
        return outdoorWeatherSuppressed;
    }

    /**
     * Resets transient storm timers and re-synchronizes suppression and ceiling anchors against the active room.
     */
    public void reset() {
        this.lightningCooldownTicks = 1600;
        ceilingDripRenderer.reset();
        if (context != null && context.getLevelManager() != null) {
            boolean isInterior = context.getInteriorManager() != null && context.getInteriorManager().isInterior();
            boolean isArena = context.getLevelManager().isInArena();
            onRoomChanged(context.getLevelManager().getCurrentRoomData(), isInterior, isArena);
        }
        snapToTarget();
    }
}