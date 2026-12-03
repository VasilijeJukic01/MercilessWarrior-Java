package platformer.gameplay.entities.enemies;

import platformer.engine.animation.Anim;
import platformer.engine.core.GameContext;
import platformer.engine.core.config.BalanceManager;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.EnemyDefeatedEvent;
import platformer.engine.event.events.effects.HitStopEvent;
import platformer.engine.physics.CollisionDetector;
import platformer.gameplay.entities.enemies.renderer.*;
import platformer.vfx.effects.ScreenEffectsManager;
import platformer.vfx.effects.particles.DustType;
import platformer.gameplay.entities.Direction;
import platformer.gameplay.entities.Entity;
import platformer.gameplay.entities.enemies.boss.Roric;
import platformer.gameplay.entities.enemies.boss.roric.RoricClone;
import platformer.gameplay.entities.player.HitResult;
import platformer.gameplay.entities.player.Player;
import platformer.gameplay.entities.player.PlayerAction;
import platformer.world.gameObjects.GameObject;
import platformer.world.levels.Level;
import platformer.gameplay.projectiles.Projectile;
import platformer.gameplay.projectiles.types.Arrow;
import platformer.gameplay.projectiles.types.Fireball;
import platformer.gameplay.spells.types.Flame;
import platformer.engine.state.types.PlayingState;

import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.util.*;
import java.util.List;
import java.util.stream.Collectors;

import static platformer.shared.constants.Constants.*;

/**
 * Manages all enemies in the active level, including polymorphic updates, rendering, combat hits, and boss clones.
 */
@SuppressWarnings("unchecked")
public class EnemyManager {

    private GameContext context;
    private ScreenEffectsManager screenEffectsManager;

    private Map<EnemyType, List<Enemy>> enemies = new HashMap<>();
    private final List<Enemy> cachedAllEnemies = new ArrayList<>();
    private final List<Enemy> unmodifiableEnemies = Collections.unmodifiableList(cachedAllEnemies);
    private final Map<EnemyType, EnemyRenderer<? extends Enemy>> enemyRenderers = new EnumMap<>(EnemyType.class);
    private final Map<Enemy, Integer> spellHitTimers = new HashMap<>();
    private final List<RoricClone> roricClones = new ArrayList<>();
    private final Random rand = new Random();

    private final CombatDirector combatDirector = new CombatDirector();
    private final Set<Enemy> processedDeaths = new HashSet<>();

    private long lastRenderErrorLogMs = 0;

    public EnemyManager() {
        initRenderers();
    }

    public void wire(GameContext context) {
        this.context = context;
    }

    private void initRenderers() {
        this.enemyRenderers.put(EnemyType.SKELETON, new SkeletonRenderer());
        this.enemyRenderers.put(EnemyType.GHOUL, new GhoulRenderer());
        this.enemyRenderers.put(EnemyType.KNIGHT, new KnightRenderer());
        this.enemyRenderers.put(EnemyType.WRAITH, new WraithRenderer());
        this.enemyRenderers.put(EnemyType.CORRUPTED_KNIGHT, new CorruptedKnightRenderer());
        this.enemyRenderers.put(EnemyType.LANCER, new LancerRenderer());
        this.enemyRenderers.put(EnemyType.RORIC, new RoricRenderer());
        this.enemyRenderers.put(EnemyType.GOBLIN, new GoblinRenderer(EnemyType.GOBLIN));
        this.enemyRenderers.put(EnemyType.GOBLIN_SOLDIER, new GoblinRenderer(EnemyType.GOBLIN_SOLDIER));
        this.enemyRenderers.put(EnemyType.GOBLIN_ASSASSIN, new GoblinRenderer(EnemyType.GOBLIN_ASSASSIN));
        this.enemyRenderers.put(EnemyType.GOBLIN_SPEARMAN, new GoblinRenderer(EnemyType.GOBLIN_SPEARMAN));
        this.enemyRenderers.put(EnemyType.GOBLIN_MAGE, new GoblinRenderer(EnemyType.GOBLIN_MAGE));
        this.enemyRenderers.put(EnemyType.BRIAR_HUSK, new StandardEnemyRenderer<>(EnemyType.BRIAR_HUSK));
        this.enemyRenderers.put(EnemyType.BLIGHT_BEAR, new StandardEnemyRenderer<>(EnemyType.BLIGHT_BEAR));
        this.enemyRenderers.put(EnemyType.WIDOW_SPIDER, new StandardEnemyRenderer<>(EnemyType.WIDOW_SPIDER));
        this.enemyRenderers.put(EnemyType.DEATH_RIDER, new StandardEnemyRenderer<>(EnemyType.DEATH_RIDER));
        this.enemyRenderers.put(EnemyType.ROOT_WEAVER, new StandardEnemyRenderer<>(EnemyType.ROOT_WEAVER));
        this.enemyRenderers.put(EnemyType.CRIMSON_SKELETON, new StandardEnemyRenderer<>(EnemyType.CRIMSON_SKELETON));
        this.enemyRenderers.put(EnemyType.ASHEN_GHOUL, new StandardEnemyRenderer<>(EnemyType.ASHEN_GHOUL));
    }

    public void loadEnemies(Level level) {
        this.enemies = level.getEnemiesMap();
        this.cachedAllEnemies.clear();
        for (List<Enemy> list : this.enemies.values()) {
            if (list != null) this.cachedAllEnemies.addAll(list);
        }
        this.combatDirector.reset();
        processedDeaths.clear();
        for (Enemy enemy : cachedAllEnemies) {
            enemy.setCombatDirector(combatDirector);
            enemy.evaluateFearState(context != null ? context.getWorldMemoryManager() : null);
        }
    }

    private <T extends Enemy> void renderEnemy(T enemy, Graphics g, int xLevelOffset, int yLevelOffset) {
        EnemyRenderer<T> renderer = (EnemyRenderer<T>) enemyRenderers.get(enemy.getEnemyType());
        if (renderer == null) return;
        renderer.render(g, enemy, xLevelOffset, yLevelOffset);
        renderer.renderStunStars(g, enemy, xLevelOffset, yLevelOffset);
    }

    private void checkEnemyDying(Enemy e) {
        if (e.getEnemyAction() == Anim.DEATH && processedDeaths.add(e)) {
            Player player = context.getPlayer();
            double cx = e.getHitBox().getCenterX();
            double cy = e.getHitBox().getCenterY();
            context.getEffectManager().spawnKillBurst(cx, cy, player.getFlipSign());
            if (context.getLightManager() != null) {
                context.getLightManager().triggerCombatLightPulse(cx, cy, scale(130), new Color(255, 95, 55), 24, 0.92f);
            }
            context.getEffectManager().spawnDustParticles(cx, cy, 16, DustType.CRITICAL_HIT, player.getFlipSign(), null);
            context.getEffectManager().spawnDustParticles(cx, cy, 12, DustType.IMPACT_SPARK, player.getFlipSign(), null);
            if (screenEffectsManager != null) {
                screenEffectsManager.triggerDirectionalShake(player.getFlipSign(), -0.25, 6.0);
            }
            EventBus.getInstance().publish(new HitStopEvent(9));

            context.getObjectManager().generateLoot(e);
            player.changeStamina(rand.nextInt(5) + 2);
            BalanceManager.EnemyBalance eb = BalanceManager.getInstance().getEnemyBalance(e.getEnemyType());
            int expRange = Math.max(1, eb.getMaxExp() - eb.getMinExp() + 1);
            int expGain = eb.getMinExp() + rand.nextInt(expRange);
            player.changeExp(expGain);
            if (eb.getTokenReward() > 0) {
                player.changeUpgradeTokens(eb.getTokenReward());
            }
            double vamp = player.getStats().getPerks().getVampiricHealPct();
            if (vamp > 0) {
                player.changeHealth(player.getMaxHealth() * vamp);
            }
            EventBus.getInstance().publish(new EnemyDefeatedEvent(e));
        }
    }

    private double[] damage(Player player) {
        double critical = 0;
        double baseDmg = player.getAttackDmg();
        double comboMult = (player.getCombatHandler() != null && !player.checkAction(PlayerAction.DASH)) ? player.getCombatHandler().getComboDamageMultiplier() : 1.0;
        double dmg = baseDmg * player.getStats().getAttackMultiplier() * comboMult;

        if (rand.nextDouble() * 100.0 < player.getStats().getCritChance()) {
            dmg *= player.getStats().getCritMultiplier();
            critical = 1;
        }
        return new double[]{dmg, critical};
    }

    private boolean checkRoricCloneShatter(Rectangle2D.Double attackBox, Player player) {
        for (RoricClone clone : roricClones) {
            if (clone.isAlive() && attackBox.intersects(clone.getHitBox()) && clone.shatter()) {
                EventBus.getInstance().publish(new HitStopEvent(7));
                int sx = (int) clone.getHitBox().getCenterX() - context.getCamera().getXOffset();
                int sy = (int) clone.getHitBox().getCenterY() - context.getCamera().getYOffset();
                screenEffectsManager.triggerShake(10, 6.0);
                screenEffectsManager.triggerShockwave(sx, sy, scale(88), 20, new Color(95, 255, 165));
                context.getEffectManager().spawnDustParticles(clone.getHitBox().getCenterX(), clone.getHitBox().getCenterY(), 18, DustType.IMPACT_SPARK, player.getFlipSign(), null);
                context.getEffectManager().spawnDamageNumber("SHATTER!", clone.getHitBox().getCenterX(), clone.getHitBox().y, new Color(95, 255, 165));
                player.changeStamina(12);
                player.changeHealth(6);
                player.addAction(PlayerAction.DASH_HIT);
                return true;
            }
        }
        return false;
    }

    public HitResult checkEnemyHit(Rectangle2D.Double attackBox, Player player) {
        if (checkRoricCloneShatter(attackBox, player)) {
            return HitResult.HIT;
        }

        HitResult result = HitResult.MISS;

        List<Enemy> intersectingEnemies = new ArrayList<>();
        for (Enemy enemy : getAllEnemies()) {
            if (!enemy.isDamageable()) continue;
            if (enemy.isAlive() && enemy.getEnemyAction() != Anim.DEATH && attackBox.intersects(enemy.getHitBox())) {
                if (enemy.getEnemyAction() == Anim.HIDE || enemy.getEnemyAction() == Anim.REVEAL) continue;
                intersectingEnemies.add(enemy);
            }
        }

        if (intersectingEnemies.isEmpty()) return HitResult.MISS;
        if (intersectingEnemies.stream().anyMatch(e -> e instanceof Roric)) return HitResult.MISS;

        intersectingEnemies.sort(Comparator.comparingDouble(e -> Math.abs(e.getHitBox().getCenterX() - player.getHitBox().getCenterX())));
        int comboIndex = (player.getCombatHandler() != null && !player.checkAction(PlayerAction.DASH)) ? player.getCombatHandler().getActiveComboIndex() : 0;
        boolean isFinisher = player.getCombatHandler() != null && !player.checkAction(PlayerAction.DASH) && player.getCombatHandler().isComboFinisher();

        double damageModifier = 1.0;
        for (Enemy enemy : intersectingEnemies) {
            double[] dmg = damage(player);
            boolean wasStunned = enemy.isStunned();
            double staggerMult = wasStunned ? 1.25 : 1.0;
            double finalDamage = dmg[0] * damageModifier * staggerMult;
            boolean isCritical = (dmg[1] == 1);

            Rectangle2D intersection = attackBox.createIntersection(enemy.getHitBox());
            enemy.setPushDirection(enemy.getHitBox().getCenterX() >= player.getHitBox().getCenterX() ? Direction.RIGHT : Direction.LEFT);

            if (enemy.hit(finalDamage, true, false)) {
                if (enemy.getEnemyAction() == Anim.BLOCK) {
                    if (result != HitResult.HIT) result = HitResult.BLOCK;
                    spawnBlockParticles((Rectangle2D.Double) intersection, player, enemy);
                }
                else {
                    result = HitResult.HIT;
                    boolean heavyImpact = isCritical || isFinisher || wasStunned;
                    int stopFrames = isCritical ? 11 : (heavyImpact ? 9 : 6);
                    EventBus.getInstance().publish(new HitStopEvent(stopFrames));
                    enemy.triggerHitFeedback(isCritical ? 145 : (heavyImpact ? 120 : 90), isCritical ? 95 : 70);
                    spawnHitParticles((Rectangle2D.Double) intersection, player, enemy, comboIndex, isCritical, isFinisher, wasStunned);

                    if (wasStunned) enemy.wakeUp();
                    else if (isFinisher && enemy.isAlive() && enemy.getEnemyAction() != Anim.DEATH && enemy.isStunnableByComboFinisher()) {
                        if (rand.nextDouble() < 0.40) {
                            enemy.freeze(150);
                        }
                    }
                    double displayDmg = Math.round(finalDamage * 10.0) / 10.0;
                    String dmgText = isCritical ? displayDmg + "!" : String.valueOf(displayDmg);
                    Color dmgColor = isCritical ? CRITICAL_COLOR : DAMAGE_COLOR;
                    context.getEffectManager().spawnDamageNumber(dmgText, enemy.getHitBox().getCenterX(), enemy.getHitBox().y, dmgColor);
                    if (damageModifier > 0.1) damageModifier *= 0.75;
                    BalanceManager.PlayerBalance pb = BalanceManager.getInstance().getPlayerBalance();
                    int stRange = Math.max(1, pb.getMeleeHitStaminaMax() - pb.getMeleeHitStaminaMin() + 1);
                    player.changeStamina(pb.getMeleeHitStaminaMin() + rand.nextInt(stRange));
                    player.getUltimateHandler().addChargeFromHit(isCritical);
                }
            }

            enemy.setCriticalHit(isCritical);
            checkEnemyDying(enemy);
            writeHitLog(enemy.getEnemyAction(), finalDamage);
            player.addAction(PlayerAction.DASH_HIT);
        }
        return result;
    }

    private void spawnBlockParticles(Rectangle2D.Double box, Player player, Enemy enemy) {
        double contactX = box.getCenterX();
        double contactY = box.getCenterY();
        enemy.triggerHitFeedback(75, 0);
        EventBus.getInstance().publish(new HitStopEvent(5));
        context.getEffectManager().spawnBlockClang(contactX, contactY, player.getFlipSign());
        if (context.getLightManager() != null) {
            context.getLightManager().triggerCombatLightPulse(contactX, contactY, scale(74), new Color(255, 220, 125), 14, 0.75f);
        }
        context.getEffectManager().spawnDustParticles(contactX, contactY, 16, DustType.BLOCK_SPARK, player.getFlipSign(), null);
        if (screenEffectsManager != null) {
            screenEffectsManager.triggerDirectionalShake(-player.getFlipSign(), 0.0, 3.2);
        }
    }

    private void spawnHitParticles(Rectangle2D.Double box, Player player, Enemy enemy, int comboIndex, boolean isCritical, boolean isFinisher, boolean wasStunned) {
        double impactX = enemy.getHitBox().getCenterX();
        double impactY = enemy.getHitBox().getCenterY();
        int screenX = (int) box.getCenterX() - context.getCamera().getXOffset();
        int screenY = (int) box.getCenterY() - context.getCamera().getYOffset();
        boolean heavy = isCritical || isFinisher || wasStunned;

        context.getEffectManager().spawnImpactGouge(impactX, impactY, player.getFlipSign(), comboIndex, heavy);

        if (isCritical) {
            screenEffectsManager.triggerFlash();
            screenEffectsManager.triggerDirectionalShake(player.getFlipSign(), 0.2, 8.0);
            screenEffectsManager.triggerShockwave(screenX, screenY, scale(54), 14, CRITICAL_COLOR);
            if (context.getLightManager() != null) {
                context.getLightManager().triggerCombatLightPulse(impactX, impactY, scale(125), CRITICAL_COLOR, 20, 1.0f);
            }
            context.getEffectManager().spawnDustParticles(impactX, impactY, 22, DustType.CRITICAL_HIT, player.getFlipSign(), null);
            context.getEffectManager().spawnDustParticles(impactX, impactY, 12, DustType.IMPACT_SPARK, player.getFlipSign(), null);
        }
        else if (isFinisher || wasStunned) {
            screenEffectsManager.triggerDirectionalShake(player.getFlipSign(), 0.15, 5.2);
            screenEffectsManager.triggerShockwave(screenX, screenY, scale(38), 12, new Color(255, 210, 120));
            if (context.getLightManager() != null) {
                context.getLightManager().triggerCombatLightPulse(impactX, impactY, scale(96), new Color(255, 195, 85), 17, 0.85f);
            }
            context.getEffectManager().spawnDustParticles(impactX, impactY, 18, DustType.IMPACT_SPARK, player.getFlipSign(), null);
            context.getEffectManager().spawnDustParticles(impactX, impactY, 10, DustType.CRITICAL_HIT, player.getFlipSign(), null);
        }
        else {
            screenEffectsManager.triggerDirectionalShake(player.getFlipSign(), 0.1, 2.8);
            if (context.getLightManager() != null) {
                context.getLightManager().triggerCombatLightPulse(impactX, impactY, scale(68), new Color(185, 240, 255), 13, 0.58f);
            }
            context.getEffectManager().spawnDustParticles(impactX, impactY, 12, DustType.IMPACT_SPARK, player.getFlipSign(), null);
        }
    }

    private void writeHitLog(Anim anim, double dmg) {
        if (anim == Anim.BLOCK) Logger.getInstance().notify("Enemy blocks player's attack.", Message.NOTIFICATION);
        else Logger.getInstance().notify("Player gives damage to enemy: " + dmg, Message.NOTIFICATION);
    }

    public void checkEnemySpellHit() {
        Flame flame = context.getSpellManager().getFlames();
        if (!flame.isActive()) return;

        BalanceManager.CombatBalance cb = BalanceManager.getInstance().getCombat();
        double spellMult = context.getPlayer().getStats().getSpellMultiplier();
        double baseFlame = cb.getFlameTickDamage() * spellMult;
        double undeadFlame = baseFlame * cb.getFlameUndeadMultiplier();

        for (Enemy enemy : getAllEnemies()) {
            if (enemy.isBoss() || !enemy.isDamageable() || !enemy.isAlive()) continue;
            Anim action = enemy.getEnemyAction();
            if (action == Anim.DEATH || action == Anim.HIDE) continue;

            if (flame.getHitBox().intersects(enemy.getHitBox())) {
                double dmg = enemy.isUndead() ? undeadFlame : baseFlame;
                enemy.spellHit(dmg);
                if (!spellHitTimers.containsKey(enemy) || spellHitTimers.get(enemy) == 0) {
                    String dmgText = String.format("%.1f", dmg * SPELL_HIT_DISPLAY_COOLDOWN);
                    context.getEffectManager().spawnDamageNumber(dmgText, enemy.getHitBox().getCenterX(), enemy.getHitBox().y, DAMAGE_COLOR);
                    spellHitTimers.put(enemy, SPELL_HIT_DISPLAY_COOLDOWN);
                }
                checkEnemyDying(enemy);
            }
        }
    }

    public void checkEnemyTrapHit(GameObject object) {
        if (!object.canDamageEnemies()) return;
        for (Enemy enemy : getAllEnemies()) {
            if (enemy.isDamageable() && enemy.isAlive() && enemy.getEnemyAction() != Anim.DEATH && object.intersects(enemy.getHitBox())) {
                enemy.hit(BalanceManager.getInstance().getCombat().getTrapInstantKillDamage(), false, false);
            }
        }
    }

    public void checkEnemyProjectileHit(List<Projectile> projectiles) {
        projectiles.stream()
                .filter(Projectile::isAlive)
                .forEach(this::checkEnemyProjectileHit);
    }

    public void checkEnemyProjectileHit(Projectile projectile) {
        BalanceManager.CombatBalance cb = BalanceManager.getInstance().getCombat();
        if (projectile instanceof Fireball) {
            double spellMult = context.getPlayer().getStats().getSpellMultiplier();
            double fbDamage = cb.getPlayerFireballDamage() * spellMult;
            for (Enemy enemy : getAllEnemies()) {
                if (!enemy.isDamageable()) continue;
                if (enemy.isAlive() && enemy.getEnemyAction() != Anim.DEATH && projectile.getShapeBounds().intersects(enemy.getHitBox())) {
                    if (enemy.hit(fbDamage, false, true)) {
                        enemy.triggerHitFeedback(90, 70);
                        String dmgText = String.format("%.1f", fbDamage);
                        context.getEffectManager().spawnDamageNumber(dmgText, enemy.getHitBox().getCenterX(), enemy.getHitBox().y, DAMAGE_COLOR);
                    }
                    checkEnemyDying(enemy);
                    if (!context.getPlayer().getStats().getPerks().isPiercingFireball()) {
                        projectile.setAlive(false);
                        break;
                    }
                }
            }
            return;
        }

        if (projectile instanceof Arrow) {
            for (Enemy enemy : getAllEnemies()) {
                if (enemy.isBoss() || !enemy.isDamageable() || !enemy.isAlive() || enemy.getEnemyAction() == Anim.DEATH) continue;
                if (projectile.getShapeBounds().intersects(enemy.getHitBox())) {
                    enemy.hit(cb.getTrapProjectileToEnemyDamage(), false, false);
                    Direction projectileDirection = projectile.getDirection();
                    enemy.setPushDirection(projectileDirection == Direction.LEFT ? Direction.RIGHT : Direction.LEFT);
                    projectile.setAlive(false);
                    checkEnemyDying(enemy);
                    break;
                }
            }
        }
    }

    private void checkEnemyAttackObject(Enemy enemy) {
        if (!enemy.isAttacking()) return;
        if (enemy.isObjectBreakFrame()) {
            context.getObjectManager().checkObjectBreakByEnemy(enemy.getAttackBox());
        }
    }

    public void applyUltimateStrike(Enemy enemy, double damage, boolean isCritical, Player player) {
        if (enemy == null || !enemy.isDamageable() || !enemy.isAlive() || enemy.getEnemyAction() == Anim.DEATH) return;

        enemy.wakeUp();
        enemy.setPushDirection(enemy.getHitBox().getCenterX() >= player.getHitBox().getCenterX() ? Direction.RIGHT : Direction.LEFT);
        if (enemy.hit(damage, false, false)) {
            enemy.triggerHitFeedback(135, 95);
            double displayDmg = Math.round(damage * 10.0) / 10.0;
            String dmgText = isCritical ? displayDmg + "!" : String.valueOf(displayDmg);
            Color dmgColor = isCritical ? CRITICAL_COLOR : DAMAGE_COLOR;
            context.getEffectManager().spawnDamageNumber(dmgText, enemy.getHitBox().getCenterX(), enemy.getHitBox().y, dmgColor);
        }

        int particleCount = isCritical ? 22 : 12;
        DustType particleType = isCritical ? DustType.CRITICAL_HIT : DustType.IMPACT_SPARK;
        context.getEffectManager().spawnImpactGouge(enemy.getHitBox().getCenterX(), enemy.getHitBox().getCenterY(), player.getFlipSign(), 2, isCritical);
        context.getEffectManager().spawnDustParticles(enemy.getHitBox().getCenterX(), enemy.getHitBox().getCenterY(), particleCount, particleType, player.getFlipSign(), null);
        context.getEffectManager().spawnDustParticles(enemy.getHitBox().getCenterX(), enemy.getHitBox().getCenterY(), 8, DustType.SW_DASH_SLASH, player.getFlipSign(), null);

        enemy.setCriticalHit(isCritical);
        checkEnemyDying(enemy);
    }

    public void update(int[][] levelData, Player player, Entity follower) {
        updateSpellHitTimers();
        List<Enemy> allEnemies = getAllEnemies();
        boolean cinematicFreeze = (context.getCutsceneManager() != null && context.getCutsceneManager().isActive()) || (context.getGameState() != null && context.getGameState().getActiveState() == PlayingState.DIALOGUE);

        if (!cinematicFreeze) combatDirector.update(allEnemies, player, follower);
        for (Enemy enemy : allEnemies) {
            if (!enemy.isAlive()) continue;
            if (enemy.getEnemyAction() == Anim.DEATH) {
                checkEnemyDying(enemy);
            }
            if (cinematicFreeze && enemy.getEnemyAction() != Anim.DEATH) {
                enemy.updateCinematicIdle(levelData);
                continue;
            }
            enemy.update(levelData, context);
            if (!enemy.isBoss()) {
                checkEnemyAttackObject(enemy);
            }
            if (enemy.getEnemyAction() == Anim.DEATH) {
                checkEnemyDying(enemy);
            }
        }
        updateClones(levelData, player);
    }

    private void updateSpellHitTimers() {
        spellHitTimers.replaceAll((k, v) -> v > 0 ? v - 1 : 0);
        spellHitTimers.keySet().removeIf(enemy -> !enemy.isAlive());
    }

    private void updateClones(int[][] levelData, Player player) {
        roricClones.forEach(clone -> clone.update(levelData, context));
        roricClones.removeIf(clone -> !clone.isAlive());
    }

    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        try {
            for (Enemy enemy : getAllEnemies()) {
                if (enemy.isAlive()) {
                    renderEnemy(enemy, g, xLevelOffset, yLevelOffset);
                }
            }
            for (RoricClone clone : roricClones) {
                if (clone.isAlive()) {
                    renderEnemy(clone, g, xLevelOffset, yLevelOffset);
                }
            }
        }
        catch (Exception e) {
            long now = System.currentTimeMillis();
            if (now - lastRenderErrorLogMs >= 1000) {
                lastRenderErrorLogMs = now;
                Logger.getInstance().notify("Render error in " + getClass().getSimpleName() + ": " + e.getMessage(), Message.ERROR);
            }
        }
    }

    public void spawnRoricClone(int spawnX, int spawnY) {
        spawnRoricCloneInternal(spawnX, spawnY, false);
    }

    public void spawnRoricSniperClone(int spawnX, int spawnY) {
        spawnRoricCloneInternal(spawnX, spawnY, true);
    }

    private void spawnRoricCloneInternal(int spawnX, int spawnY, boolean sniperMode) {
        Player player = context.getPlayer();
        RoricClone clone = new RoricClone(spawnX, spawnY, sniperMode);
        clone.getHitBox().x = spawnX;
        if (!sniperMode && context.getLevelManager() != null && context.getLevelManager().getCurrentLevel() != null) {
            int[][] lvlData = context.getLevelManager().getCurrentLevel().getLvlData();
            double floorY = CollisionDetector.getGroundY(spawnX, 4.0 * TILES_SIZE, lvlData);
            clone.getHitBox().y = floorY - clone.getHitBox().height - 1;
        }
        else clone.getHitBox().y = spawnY;
        clone.aimAtPlayer(player);
        roricClones.add(clone);
    }

    public void fireAllSniperClones() {
        for (RoricClone clone : roricClones) {
            if (clone.isAlive() && clone.isSniperMode()) {
                clone.fireSniperShotNow();
            }
        }
    }

    public void clearRoricClones() {
        for (RoricClone clone : roricClones) {
            clone.kill();
        }
        roricClones.clear();
    }

    /**
     * Returns true if at least one boss in the current room is alive and not currently dying.
     */
    public boolean hasAliveBoss() {
        for (Enemy enemy : cachedAllEnemies) {
            if (enemy.isAlive() && enemy.isBoss() && enemy.getEnemyAction() != Anim.DEATH) {
                return true;
            }
        }
        return false;
    }

    public boolean isBossFightActive() {
        for (Enemy enemy : cachedAllEnemies) {
            if (enemy.isBossFightActive()) return true;
        }
        return false;
    }

    public void reset() {
        combatDirector.reset();
        spellHitTimers.clear();
        clearRoricClones();
        processedDeaths.clear();
        resetEnemies();
    }

    private void resetEnemies() {
        if (context != null && context.getLevelManager() != null && context.getLevelManager().getCurrentLevel() != null) {
            loadEnemies(context.getLevelManager().getCurrentLevel());
        }
        else {
            cachedAllEnemies.clear();
            for (List<Enemy> list : enemies.values()) {
                if (list != null) {
                    list.forEach(Enemy::reset);
                    cachedAllEnemies.addAll(list);
                }
            }
        }
    }

    public List<Enemy> getAllEnemies() {
        return unmodifiableEnemies;
    }

    public Roric getRoricInstance() {
        return getEnemies(Roric.class).stream().findFirst().orElse(null);
    }

    private <T> List<T> getEnemies(Class<T> enemyType) {
        return getAllEnemies().stream()
                .filter(enemyType::isInstance)
                .map(enemyType::cast)
                .collect(Collectors.toList());
    }

    public void injectScreenEffectsManager(ScreenEffectsManager screenEffectsManager) {
        this.screenEffectsManager = screenEffectsManager;
    }

    public Enemy spawnEnemy(EnemyType type, int worldX, int worldY) {
        if (type == null || type == EnemyType.MAX) return null;
        Enemy enemy = EnemyFactory.create(type, worldX, worldY);
        if (enemy == null) return null;

        if (context != null && context.getLevelManager() != null && context.getLevelManager().getCurrentLevel() != null) {
            int[][] lvlData = context.getLevelManager().getCurrentLevel().getLvlData();
            double groundY = CollisionDetector.getGroundY(worldX, worldY, lvlData);
            enemy.getHitBox().x = worldX;
            enemy.getHitBox().y = groundY - enemy.getHitBox().height - 1;
        }

        enemy.setCombatDirector(combatDirector);
        enemy.evaluateFearState(context != null ? context.getWorldMemoryManager() : null);
        enemies.computeIfAbsent(type, k -> new ArrayList<>()).add(enemy);
        cachedAllEnemies.add(enemy);
        return enemy;
    }
}