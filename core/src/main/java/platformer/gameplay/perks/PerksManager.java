package platformer.gameplay.perks;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import platformer.engine.animation.AssetManager;
import platformer.engine.core.Framework;
import platformer.engine.core.GameContext;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.progression.PerkUnlockedEvent;

import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.util.*;
import java.util.stream.Collectors;

import static platformer.shared.constants.FilePaths.PERKS_PATH;

/**
 * Class that is responsible for managing all the perks in the game.
 * It holds references to all the perks and provides methods for upgrading and unlocking them.
 */
public class PerksManager {

    private GameContext context;
    private final ArrayList<Perk> perks = new ArrayList<>();

    public void wire(GameContext context) {
        this.context = context;
    }

    private PerksBonus getPerksBonus() {
        return context.getPlayer().getStats().getPerks();
    }

    private void loadPerksFromFile() {
        try (InputStreamReader reader = new InputStreamReader(AssetManager.getInstance().getResourceAsStream(PERKS_PATH))) {
            Type listType = new TypeToken<List<Perk>>() {}.getType();
            List<Perk> loaded = new Gson().fromJson(reader, listType);
            if (loaded != null) {
                this.perks.addAll(loaded);
                for (Perk perk : this.perks) {
                    perk.loadImage();
                    perk.setLocked(!perk.isStartPerk());
                }
            }
        } catch (Exception e) {
            Logger.getInstance().notify("Failed to load perks.json! " + e.getMessage(), Message.ERROR);
        }
    }

    /**
     * Attempts to upgrade a perk for the player.
     *
     * @param slot The grid slot of the perk to upgrade.
     */
    public void upgrade(int slot) {
        Optional<Perk> targetPerkOpt = perks.stream().filter(p -> p.getSlot() == slot).findFirst();
        if (targetPerkOpt.isEmpty()) return;

        Perk targetPerk = targetPerkOpt.get();
        if (targetPerk.isLocked() || targetPerk.isUpgraded()) return;

        if (Framework.getInstance().getAccount().getTokens() < targetPerk.getCost()) {
            Logger.getInstance().notify("Not enough tokens to upgrade perk: " + targetPerk.getName(), Message.WARNING);
            return;
        }

        context.getGameState().getPlayer().changeUpgradeTokens(-targetPerk.getCost());

        targetPerk.setUpgraded(true);
        applyPerkBonuses(targetPerk);
        unlockAdjacentPerks(targetPerk);

        Framework.getInstance().getAccount().setPerks(getUpgradedPerks());
        EventBus.getInstance().publish(new PerkUnlockedEvent(targetPerk));
    }

    /**
     * Unlocks perks adjacent to a newly upgraded perk.
     *
     * @param upgradedPerk The perk that was just upgraded.
     */
    private void unlockAdjacentPerks(Perk upgradedPerk) {
        if (upgradedPerk.getUnlocks() == null) return;
        for (int unlockedSlot : upgradedPerk.getUnlocks()) {
            perks.stream()
                    .filter(p -> p.getSlot() == unlockedSlot)
                    .findFirst()
                    .ifPresent(perkToUnlock -> perkToUnlock.setLocked(false));
        }
    }

    /**
     * Applies the bonuses of a given perk to the global PerksBonus.
     *
     * @param perk The perk whose bonuses should be applied.
     */
    private void applyPerkBonuses(Perk perk) {
        if (perk.getBonuses() == null) return;
        PerksBonus bonusManager = getPerksBonus();

        for (Map.Entry<String, Double> bonus : perk.getBonuses().entrySet()) {
            String key = bonus.getKey().toLowerCase();
            double value = bonus.getValue();

            switch (key) {
                case "exp" -> bonusManager.setBonusExp(bonusManager.getBonusExp() + (int) value);
                case "cooldown" -> bonusManager.setBonusCooldown(bonusManager.getBonusCooldown() + value);
                case "fireball" -> bonusManager.setFireball(value > 0);
                case "power" -> bonusManager.setBonusPower(bonusManager.getBonusPower() + (int) value);
                case "coin" -> bonusManager.setBonusCoin(bonusManager.getBonusCoin() + (int) value);
                case "attack" -> bonusManager.setBonusAttack(bonusManager.getBonusAttack() + (int) value);
                case "transform" -> bonusManager.setTransform(value > 0);
                case "health" -> bonusManager.setBonusHealth(bonusManager.getBonusHealth() + (int) value);
                case "dashcooldown" -> bonusManager.setDashCooldown(bonusManager.getDashCooldown() + value);
                case "restorepower" -> bonusManager.setRestorePower(value > 0);
                case "deflect" -> bonusManager.setDeflect(value > 0);
                case "lavawalk" -> bonusManager.setLavaWalk(value > 0);
                case "criticalhitchance" -> bonusManager.setCriticalHitChance(bonusManager.getCriticalHitChance() + (int) value);
                case "critmultiplier" -> bonusManager.setCritMultiplierBonus(bonusManager.getCritMultiplierBonus() + value);
                case "vampiric" -> bonusManager.setVampiricHealPct(bonusManager.getVampiricHealPct() + value);
                case "defense" -> bonusManager.setDefenseBonus(bonusManager.getDefenseBonus() + value);
                case "spelldamage" -> bonusManager.setSpellDamageBonus(bonusManager.getSpellDamageBonus() + value);
                case "flamecostreduction" -> bonusManager.setFlameCostReduction(bonusManager.getFlameCostReduction() + value);
                case "transformcostreduction" -> bonusManager.setTransformCostReduction(bonusManager.getTransformCostReduction() + value);
                case "piercingfireball" -> bonusManager.setPiercingFireball(value > 0);
                case "dashslash" -> bonusManager.setDashSlash(value > 0);
                default -> Logger.getInstance().notify("Unknown perk bonus key: " + key, Message.WARNING);
            }
        }
    }

    /**
     * Loads the player's saved perk progress.
     * It iterates through the list of saved perk IDs and applies their bonuses.
     *
     * @param upgradedPerkIds A list of perk IDs that the player has unlocked.
     */
    public void loadUnlockedPerks(List<String> upgradedPerkIds) {
        if (upgradedPerkIds == null) return;

        Set<String> upgradedIdSet = new HashSet<>(upgradedPerkIds);
        for (Perk perk : perks) {
            if (upgradedIdSet.contains(perk.getId())) {
                perk.setUpgraded(true);
                perk.setLocked(false);
                applyPerkBonuses(perk);
            }
        }

        perks.stream()
                .filter(Perk::isUpgraded)
                .forEach(this::unlockAdjacentPerks);
    }

    /**
     * Gathers a list of IDs of all currently upgraded perks.
     *
     * @return A list of strings, where each string is the unique ID of an upgraded perk.
     */
    public List<String> getUpgradedPerks() {
        return perks.stream()
                .filter(Perk::isUpgraded)
                .map(Perk::getId)
                .collect(Collectors.toList());
    }

    /**
     * Resets all perks and bonuses to their initial state.
     */
    public void reset() {
        if (context != null && context.getPlayer() != null) {
            getPerksBonus().reset();
        }
        perks.clear();
        loadPerksFromFile();
    }

    public List<Perk> getPerks() {
        return perks;
    }
}
