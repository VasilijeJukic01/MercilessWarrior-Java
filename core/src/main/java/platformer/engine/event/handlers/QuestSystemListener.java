package platformer.engine.event.handlers;

import platformer.engine.event.events.world.CrateDestroyedEvent;
import platformer.engine.event.events.combat.EnemyDefeatedEvent;
import platformer.engine.event.events.progression.ItemPurchasedEvent;
import platformer.engine.event.events.progression.PerkUnlockedEvent;
import platformer.gameplay.entities.enemies.Enemy;
import platformer.world.quests.QuestManager;
import platformer.world.quests.QuestObjectiveType;

/**
 * Pure data-driven listener that forwards game events to {@link QuestManager}.
 */
public class QuestSystemListener {

    private final QuestManager questManager;

    public QuestSystemListener(QuestManager questManager) {
        this.questManager = questManager;
    }

    /**
     * Handles the EnemyDefeatedEvent to update relevant quests.
     *
     * @param event The event object containing the defeated enemy.
     */
    public void onEnemyDefeated(EnemyDefeatedEvent event) {
        Enemy enemy = event.defeatedEnemy();
        String exactType = enemy.getEnemyType().name();
        String familyTarget = enemy.getDefinition().getQuestTargetOrDefault(exactType);

        questManager.updateQuestProgress(QuestObjectiveType.KILL, familyTarget);
        if (!familyTarget.equalsIgnoreCase(exactType)) {
            questManager.updateQuestProgress(QuestObjectiveType.KILL, exactType);
        }
    }

    /**
     * Handles the CrateDestroyedEvent to update relevant quests.
     *
     * @param event The event object.
     */
    public void onCrateDestroyed(CrateDestroyedEvent event) {
        questManager.updateQuestProgress(QuestObjectiveType.COLLECT, "CRATE");
    }

    /**
     * Handles the PerkUnlockedEvent to update relevant quests.
     *
     * @param event The event object containing the unlocked perk.
     */
    public void onPerkUnlocked(PerkUnlockedEvent event) {
        questManager.updateQuestProgress(QuestObjectiveType.UPGRADE, event.unlockedPerk().getId());
    }

    /**
     * Handles the ItemPurchasedEvent to update relevant quests.
     *
     * @param event The event object containing the purchased item.
     */
    public void onItemPurchased(ItemPurchasedEvent event) {
        questManager.updateQuestProgress(QuestObjectiveType.COLLECT, event.purchasedItem().getItemId(), Math.max(1, event.quantity()));
    }
}