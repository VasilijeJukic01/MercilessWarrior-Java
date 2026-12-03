package platformer.model.effects;

import platformer.animation.SpriteManager;
import platformer.core.Framework;
import platformer.core.GameContext;
import platformer.core.Settings;
import platformer.model.effects.combat.CombatSlashEffect;
import platformer.model.effects.particles.*;
import platformer.model.effects.text.DamageNumber;
import platformer.model.effects.text.ItemPickupText;
import platformer.model.effects.weather.WeatherManager;
import platformer.model.entities.Entity;
import platformer.model.entities.player.Player;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

import static platformer.constants.AnimConstants.*;
import static platformer.constants.Constants.*;
import static platformer.constants.FilePaths.PARTICLE_SHEET;
import static platformer.constants.FilePaths.SMOKE_SHEET;

/**
 * Manages combat particles, slash arcs, floating combat text, and time/weather-responsive ambient world particles.
 */
public class EffectManager {

    private GameContext context;

    private final List<DustParticle> foregroundParticles = new ArrayList<>();
    private final List<DustParticle> backgroundParticles = new ArrayList<>();
    private final List<CombatSlashEffect> combatSlashEffects = new ArrayList<>();
    private final List<DamageNumber> damageNumbers = new ArrayList<>();
    private final List<ItemPickupText> itemPickupTexts = new ArrayList<>();
    private final Random rand = new Random();

    private int itemTextYOffset = 0;
    private int itemTextCooldown = 0;
    private static final int ITEM_TEXT_COOLDOWN_MAX = 20;

    // Ambient Effects
    private AmbientParticle[] ambientParticles;
    private SmokeParticle[] smokeParticles;
    private WindParticle[] windParticles;
    private FallingLeafParticle[] fallingLeafParticles;
    private SunbeamParticle[] sunbeamParticles;

    private final AmbientParticleFactory ambientParticleFactory;
    private boolean ambientEffectsActive = true;
    private float dayFactor = 0.0f;
    private float nightFactor = 1.0f;

    // TODO: Temporary
    private boolean stormPeakMode = false;
    private double stormIntensity = 1.0;

    private BufferedImage[] smokeParticleFrames;
    private final Map<Integer, BufferedImage[]> dustParticleCache = new HashMap<>();

    public EffectManager() {
        this.ambientParticleFactory = new AmbientParticleFactory();
        this.ambientParticles = new AmbientParticle[0];
        this.smokeParticles = new SmokeParticle[0];
        this.windParticles = new WindParticle[0];
        this.fallingLeafParticles = new FallingLeafParticle[0];
        this.sunbeamParticles = new SunbeamParticle[0];
        preloadAmbientParticleAssets();
    }

    public void wire(GameContext context) {
        this.context = context;
    }

    /**
     * Pre-loads and caches all image assets required for ambient particles.
     */
    public void preloadAmbientParticleAssets() {
        this.smokeParticleFrames = SpriteManager.getInstance().loadFromSprite(SMOKE_SHEET, 1, 0, SMOKE_W, SMOKE_H, 0, SMOKE_W, SMOKE_H);
        for (int baseSize = 5; baseSize < 15; baseSize++) {
            int s = (int) (baseSize * SCALE);
            dustParticleCache.computeIfAbsent(s, sz ->
                    SpriteManager.getInstance().loadFromSprite(PARTICLE_SHEET, DEFAULT_PARTICLE_FRAMES, 0, sz, sz, 0, PARTICLE_W, PARTICLE_H)
            );
        }
    }

    private AmbientParticle[] loadDustParticles() {
        AmbientParticle[] fireflies = new AmbientParticle[PARTICLES_CAP];
        for (int i = 0; i < fireflies.length; i++) {
            int xPos = rand.nextInt(GAME_WIDTH - 10) + 10;
            int yPos = rand.nextInt(GAME_HEIGHT - 10) + 10;
            int size = (int) ((rand.nextInt(15 - 5) + 5) * SCALE);
            BufferedImage[] images = dustParticleCache.computeIfAbsent(size, s ->
                    SpriteManager.getInstance().loadFromSprite(PARTICLE_SHEET, DEFAULT_PARTICLE_FRAMES, 0, s, s, 0, PARTICLE_W, PARTICLE_H)
            );

            String key = "DefaultParticle" + size;
            AmbientParticleType ambientParticleType = ambientParticleFactory.getParticleImage(key, images);
            fireflies[i] = new AmbientParticle(ambientParticleType, size, xPos, yPos);
        }
        return fireflies;
    }

    private SmokeParticle[] loadSmokeParticles() {
        int smokeCount = PARTICLES_CAP / 2;
        SmokeParticle[] smoke = new SmokeParticle[smokeCount];
        for (int i = 0; i < smoke.length; i++) {
            smoke[i] = new SmokeParticle(smokeParticleFrames);
        }
        return smoke;
    }

    private WindParticle[] loadWindParticles(int levelWidth, int levelHeight) {
        int windCount = PARTICLES_CAP * 3;
        WindParticle[] wind = new WindParticle[windCount];
        for (int i = 0; i < wind.length; i++) {
            wind[i] = new WindParticle(levelWidth, levelHeight);
        }
        return wind;
    }

    private FallingLeafParticle[] loadFallingLeafParticles(int levelWidth, int levelHeight) {
        int leafCount = (int) (PARTICLES_CAP * 1.8);
        FallingLeafParticle[] leaves = new FallingLeafParticle[leafCount];
        for (int i = 0; i < leaves.length; i++) {
            leaves[i] = new FallingLeafParticle(levelWidth, levelHeight);
        }
        return leaves;
    }

    private SunbeamParticle[] loadSunbeamParticles(int levelWidth, int levelHeight) {
        int beamCount = Math.max(6, (levelWidth / (TILES_SIZE * 5)));
        SunbeamParticle[] beams = new SunbeamParticle[beamCount];
        for (int i = 0; i < beams.length; i++) {
            beams[i] = new SunbeamParticle(levelWidth, levelHeight, i, beamCount);
        }
        return beams;
    }

    public void reinitializeAmbientParticles(int levelWidth, int levelHeight) {
        this.ambientParticles = loadDustParticles();
        this.smokeParticles = loadSmokeParticles();
        this.windParticles = loadWindParticles(levelWidth, levelHeight);
        this.fallingLeafParticles = loadFallingLeafParticles(levelWidth, levelHeight);
        this.sunbeamParticles = loadSunbeamParticles(levelWidth, levelHeight);
    }

    public void spawnDustParticles(double x, double y, int count, DustType type, int flipSign, Entity target) {
        Settings settings = Framework.getInstance().getGame().getSettings();
        int adjustedCount = (int) (count * settings.getParticleDensity());

        for (int i = 0; i < adjustedCount; i++) {
            double yOffset = 0;
            if (type == DustType.DASH) {
                yOffset = (rand.nextDouble() - 0.5) * (target.getHitBox().height * 0.8);
            }
            else if (type == DustType.JUMP_PAD) {
                yOffset = target.getHitBox().height * 0.5;
            }

            DustParticle particle = ParticleFactory.createParticle((int) x, (int) (y + yOffset), 0, type, flipSign, target);

            if (type == DustType.WALL_SLIDE) backgroundParticles.add(particle);
            else foregroundParticles.add(particle);
        }
    }

    public void spawnSwordSwingArc(double worldX, double worldY, int flipSign, int comboIndex, boolean transformed) {
        combatSlashEffects.add(CombatSlashEffect.createSwingArc(worldX, worldY, flipSign, comboIndex, transformed));
    }

    public void spawnImpactGouge(double worldX, double worldY, int flipSign, int comboIndex, boolean heavyOrCrit) {
        combatSlashEffects.add(CombatSlashEffect.createImpactGouge(worldX, worldY, flipSign, comboIndex, heavyOrCrit));
    }

    public void spawnBlockClang(double worldX, double worldY, int flipSign) {
        combatSlashEffects.add(CombatSlashEffect.createBlockClang(worldX, worldY, flipSign));
    }

    public void spawnKillBurst(double worldX, double worldY, int flipSign) {
        combatSlashEffects.add(CombatSlashEffect.createKillBurst(worldX, worldY, flipSign));
    }

    public void spawnAura(Entity target, int count) {
        if (isAuraActive(target)) return;
        spawnDustParticles(target.getHitBox().getCenterX(), target.getHitBox().getCenterY(), count / 2, DustType.SW_AURA_PULSE, 0, target);
        spawnDustParticles(target.getHitBox().getCenterX(), target.getHitBox().getCenterY(), count, DustType.SW_CHANNELING_AURA, 0, target);
        spawnDustParticles(target.getHitBox().getCenterX(), target.getHitBox().getCenterY(), count, DustType.SW_AURA_CRACKLE, 0, target);
    }

    public void clearAura(Entity target) {
        foregroundParticles.removeIf(p -> p.getTarget() == target && (p.getType() == DustType.SW_CHANNELING_AURA || p.getType() == DustType.SW_AURA_PULSE || p.getType() == DustType.SW_AURA_CRACKLE));
    }

    public boolean isAuraActive(Entity target) {
        return foregroundParticles.stream()
                .anyMatch(p -> p.getTarget() == target && (p.getType() == DustType.SW_CHANNELING_AURA || p.getType() == DustType.SW_AURA_PULSE || p.getType() == DustType.SW_AURA_CRACKLE));
    }

    public void spawnDamageNumber(String text, double x, double y, Color color) {
        if (!Framework.getInstance().getGame().getSettings().isShowDamageCounters()) return;
        damageNumbers.add(new DamageNumber(text, x, y, color));
    }

    public void spawnItemPickupText(String text, Player player, Color color) {
        int yOffset = itemTextYOffset;
        itemPickupTexts.add(new ItemPickupText(text, player, yOffset, color));
        itemTextYOffset += (int) (15 * SCALE);
        itemTextCooldown = ITEM_TEXT_COOLDOWN_MAX;
    }

    /**
     * Clears all active foreground particles of a specific type associated with a target entity.
     */
    public void clearParticlesByType(Entity target, DustType type) {
        foregroundParticles.removeIf(p -> p.getTarget() == target && p.getType() == type);
    }

    // Core
    public void update() {
        updateCombatEffectsOnly();
        if (!ambientEffectsActive) return;

        WeatherManager wm = (context != null) ? context.getWeatherManager() : null;
        float wind = (wm != null) ? wm.getWindIntensity() : 0.12f;
        float rain = (wm != null) ? wm.getRainIntensity() : 0.0f;
        float cloud = (wm != null) ? wm.getCloudCover() : 0.0f;

        Arrays.stream(smokeParticles).forEach(SmokeParticle::update);
        if (stormPeakMode) {
            Arrays.stream(ambientParticles).forEach(AmbientParticle::update);
            Arrays.stream(windParticles).forEach(p -> p.update(stormIntensity));
        }
        else {
            float fireflyVis = nightFactor * Math.max(0.0f, 1.0f - rain * 0.85f);
            if (fireflyVis > 0.02f) {
                Arrays.stream(ambientParticles).forEach(AmbientParticle::update);
            }
            if (nightFactor > 0.02f) {
                double windMult = 1.0 + wind * 0.85;
                Arrays.stream(windParticles).forEach(p -> p.update(windMult));
            }
            float leafVis = getLeafVisibility(wind, rain);
            if (leafVis > 0.02f) {
                Arrays.stream(fallingLeafParticles).forEach(p -> p.update(wind));
            }
            float sunbeamVis = getSunbeamVisibility(cloud);
            if (sunbeamVis > 0.02f) {
                Arrays.stream(sunbeamParticles).forEach(SunbeamParticle::update);
            }
        }
    }

    /**
     * Updates active combat particles, slash effects, and floating text while keeping all ambient world particles frozen.
     */
    public void updateCombatEffectsOnly() {
        if (itemTextCooldown > 0) itemTextCooldown--;
        else itemTextYOffset = 0;
        updateParticleList(foregroundParticles);
        updateParticleList(backgroundParticles);
        updateCombatSlashEffects();
        updateDamageNumbers();
        updateItemPickupTexts();
    }

    private void updateParticleList(List<DustParticle> particles) {
        for (int i = particles.size() - 1; i >= 0; i--) {
            DustParticle p = particles.get(i);
            p.update();
            if (!p.isActive()) particles.remove(i);
        }
    }

    private void updateCombatSlashEffects() {
        for (int i = combatSlashEffects.size() - 1; i >= 0; i--) {
            CombatSlashEffect fx = combatSlashEffects.get(i);
            fx.update();
            if (!fx.isActive()) combatSlashEffects.remove(i);
        }
    }

    private void updateDamageNumbers() {
        for (int i = damageNumbers.size() - 1; i >= 0; i--) {
            DamageNumber dn = damageNumbers.get(i);
            dn.update();
            if (!dn.isActive()) damageNumbers.remove(i);
        }
    }

    private void updateItemPickupTexts() {
        for (int i = itemPickupTexts.size() - 1; i >= 0; i--) {
            ItemPickupText text = itemPickupTexts.get(i);
            text.update();
            if (!text.isActive()) itemPickupTexts.remove(i);
        }
    }

    public void updateTimeOfDay(TimeCycleManager timeCycleManager) {
        if (timeCycleManager == null) return;
        this.dayFactor = timeCycleManager.getDaylightFactor();
        this.nightFactor = timeCycleManager.getNightFactor();
    }

    private float getSunbeamVisibility(float cloudCover) {
        return dayFactor * Math.max(0.0f, 1.0f - cloudCover * 0.92f);
    }

    private float getLeafVisibility(float windIntensity, float rainIntensity) {
        float base = Math.max(dayFactor, windIntensity * 0.70f);
        return base * Math.max(0.28f, 1.0f - rainIntensity * 0.55f);
    }

    public void renderAmbientEffectsAbove(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (!ambientEffectsActive) return;
        Graphics2D g2d = (Graphics2D) g;
        if (stormPeakMode) {
            Arrays.stream(windParticles).forEach(p -> p.render(g2d, xLevelOffset, yLevelOffset, 1.0f));
            return;
        }

        WeatherManager wm = (context != null) ? context.getWeatherManager() : null;
        float wind = (wm != null) ? wm.getWindIntensity() : 0.12f;
        float rain = (wm != null) ? wm.getRainIntensity() : 0.0f;
        float cloud = (wm != null) ? wm.getCloudCover() : 0.0f;

        if (nightFactor > 0.02f) {
            float nightMoteVis = nightFactor * Math.max(0.25f, 1.0f - rain * 0.65f);
            Arrays.stream(windParticles).forEach(p -> p.render(g2d, xLevelOffset, yLevelOffset, nightMoteVis));
        }

        float sunbeamVis = getSunbeamVisibility(cloud);
        if (sunbeamVis > 0.02f) {
            Arrays.stream(sunbeamParticles).forEach(p -> p.render(g2d, xLevelOffset, yLevelOffset, sunbeamVis));
        }

        float leafVis = getLeafVisibility(wind, rain);
        if (leafVis > 0.02f) {
            Arrays.stream(fallingLeafParticles).forEach(p -> p.render(g2d, xLevelOffset, yLevelOffset, leafVis));
        }
    }

    public void renderAmbientEffects(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (!ambientEffectsActive) return;
        Graphics2D g2d = (Graphics2D) g;
        Arrays.stream(smokeParticles).forEach(p -> p.render(g2d));

        WeatherManager wm = (context != null) ? context.getWeatherManager() : null;
        float rain = (wm != null) ? wm.getRainIntensity() : 0.0f;
        float visibility = stormPeakMode ? 1.0f : nightFactor * Math.max(0.0f, 1.0f - rain * 0.85f);
        if (visibility > 0.02f) {
            Composite old = g2d.getComposite();
            g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, visibility));
            Arrays.stream(ambientParticles).forEach(p -> p.render(g2d));
            g2d.setComposite(old);
        }
    }

    public void renderForegroundEffects(Graphics g, int xLevelOffset, int yLevelOffset) {
        renderCombatSlashEffects(g, xLevelOffset, yLevelOffset);
        renderParticleList(g, xLevelOffset, yLevelOffset, foregroundParticles);
        renderDamageNumbers(g, xLevelOffset, yLevelOffset);
        renderItemPickupTexts(g, xLevelOffset, yLevelOffset);
    }

    public void renderBackgroundEffects(Graphics g, int xLevelOffset, int yLevelOffset) {
        renderParticleList(g, xLevelOffset, yLevelOffset, backgroundParticles);
    }

    private void renderCombatSlashEffects(Graphics g, int xLevelOffset, int yLevelOffset) {
        for (int i = 0; i < combatSlashEffects.size(); i++) {
            combatSlashEffects.get(i).render(g, xLevelOffset, yLevelOffset);
        }
    }

    private void renderParticleList(Graphics g, int xLevelOffset, int yLevelOffset, List<DustParticle> particles) {
        for (int i = 0; i < particles.size(); i++) {
            particles.get(i).render(g, xLevelOffset, yLevelOffset);
        }
    }

    private void renderDamageNumbers(Graphics g, int xLevelOffset, int yLevelOffset) {
        for (int i = 0; i < damageNumbers.size(); i++) {
            damageNumbers.get(i).render(g, xLevelOffset, yLevelOffset);
        }
    }

    private void renderItemPickupTexts(Graphics g, int xLevelOffset, int yLevelOffset) {
        for (int i = 0; i < itemPickupTexts.size(); i++) {
            itemPickupTexts.get(i).render(g, xLevelOffset, yLevelOffset);
        }
    }

    public void reset() {
        foregroundParticles.clear();
        backgroundParticles.clear();
        combatSlashEffects.clear();
        damageNumbers.clear();
        itemPickupTexts.clear();
        itemTextYOffset = 0;
        itemTextCooldown = 0;
        Arrays.stream(windParticles).forEach(p -> p.reset(true));
    }

    public void setAmbientEffectsActive(boolean ambientEffectsActive) {
        this.ambientEffectsActive = ambientEffectsActive;
    }

    public void setStormPeakMode(boolean stormPeakMode) {
        this.stormPeakMode = stormPeakMode;
        this.stormIntensity = 1.0;
        Arrays.stream(windParticles).forEach(p -> p.setStormPeakMode(stormPeakMode));
    }

    public void setStormIntensity(double stormIntensity) {
        this.stormIntensity = stormIntensity;
    }
}