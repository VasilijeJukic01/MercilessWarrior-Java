package platformer.gameplay.inventory;

import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.system.PreSaveEvent;
import platformer.gameplay.entities.player.Player;
import platformer.gameplay.inventory.handlers.BackpackHandler;
import platformer.gameplay.inventory.handlers.EquipmentHandler;
import platformer.gameplay.inventory.item.InventoryItem;

import java.util.*;

/**
 * Class that represents the player's inventory.
 * It provides methods to manage items in the inventory.
 */
public class Inventory {

    private final EquipmentHandler equipmentHandler;
    private final BackpackHandler backpackHandler;
    private final String[] quickUseSlots = new String[4];

    public Inventory() {
        this(true, new InventoryBonus());
    }

    public Inventory(boolean registerSaveListener) {
        this(registerSaveListener, new InventoryBonus());
    }

    public Inventory(boolean registerSaveListener, InventoryBonus equipmentBonus) {
        this.equipmentHandler = new EquipmentHandler(equipmentBonus);
        this.backpackHandler = new BackpackHandler(equipmentHandler);
        Arrays.fill(quickUseSlots, null);
        if (registerSaveListener) {
            EventBus.getInstance().register(PreSaveEvent.class, e -> syncAccount());
        }
    }

    /**
     * Uses an item from the backpack.
     *
     * @param index the index of the item in the backpack
     */
    public void useItem(int index, Player player) {
        backpackHandler.useItem(index, player);
        checkQuickSlots();
    }

    /**
     * Uses an item from a quick-use slot.
     *
     * @param slotIndex The index of the quick-use slot (0-3).
     * @param player The player using the item.
     */
    public void useQuickSlotItem(int slotIndex, Player player) {
        if (slotIndex < 0 || slotIndex >= quickUseSlots.length) return;

        String itemId = quickUseSlots[slotIndex];
        if (itemId == null) return;
        Optional<InventoryItem> itemToUse = backpackHandler.getBackpack().stream()
                .filter(Objects::nonNull)
                .filter(item -> item.getItemId().equals(itemId))
                .findFirst();

        itemToUse.ifPresent(item -> useItem(backpackHandler.getBackpack().indexOf(item), player));
    }

    /**
     * Assigns an item from the backpack to a quick-use slot.
     *
     * @param backpackIndex The index of the item in the backpack.
     * @param quickSlotIndex The index of the quick-use slot (0-3).
     */
    public void assignToQuickSlot(int backpackIndex, int quickSlotIndex) {
        if (backpackIndex < 0 || backpackIndex >= backpackHandler.getBackpack().size() || quickSlotIndex >= quickUseSlots.length) return;
        InventoryItem item = backpackHandler.getBackpack().get(backpackIndex);
        if (item != null && item.getItemId().contains("POTION")) {
            quickUseSlots[quickSlotIndex] = item.getItemId();
        }
    }

    /**
     * Equips an item from the backpack.
     *
     * @param index the index of the item in the backpack
     */
    public void equipItem(int index) {
        equipmentHandler.equipItem(backpackHandler, index);
    }

    /**
     * Drops an item from the backpack.
     *
     * @param index the index of the item in the backpack
     */
    public void dropItem(int index) {
        backpackHandler.dropItem(index);
    }

    public void swapBackpackItems(int index1, int index2) {
        backpackHandler.swapItems(index1, index2);
    }

    public void moveEquipToBackpack(int equipIndex, int backpackIndex) {
        InventoryItem unequippedItem = equipmentHandler.unequipItem(equipIndex);
        if (unequippedItem == null) return;

        InventoryItem itemInBackpackSlot = backpackHandler.getBackpack().get(backpackIndex);
        backpackHandler.setItemAt(backpackIndex, unequippedItem);

        if (itemInBackpackSlot != null) {
            if (equipmentHandler.canEquipItem(itemInBackpackSlot, equipIndex)) {
                equipmentHandler.getEquipped()[equipIndex] = itemInBackpackSlot;
                equipmentHandler.updateBonuses();
                for (int i=0; i < backpackHandler.getBackpack().size(); i++) {
                    if (backpackHandler.getBackpack().get(i) == itemInBackpackSlot) {
                        backpackHandler.setItemAt(i, null);
                        break;
                    }
                }
            }
            else backpackHandler.addItemToBackpack(itemInBackpackSlot);
        }
        backpackHandler.refreshAccountItems();
    }

    public void swapEquipmentItems(int index1, int index2) {
        if (equipmentHandler.swapItems(index1, index2)) {
            backpackHandler.refreshAccountItems();
        }
    }

    /**
     * Unequips an item from the equipment.
     *
     * @param index the index of the item in the equipment
     */
    public void unequipItem(int index) {
        InventoryItem unequippedItem = equipmentHandler.unequipItem(index);
        if (unequippedItem != null) {
            backpackHandler.addItemToBackpack(unequippedItem);
        }
    }

    /**
     * Adds an item to the backpack.
     *
     * @param item the item to be added
     */
    public void addItemToBackpack(InventoryItem item) {
        backpackHandler.addItemToBackpack(item);
    }

    public InventoryItem splitBackpackStack(int index) {
        return backpackHandler.splitStack(index);
    }

    public void revertSplit(int originalIndex, InventoryItem splitItem) {
        backpackHandler.revertSplit(originalIndex, splitItem);
    }

    /**
     * Places an item directly into a specific backpack slot.
     * Primarily used for placing a split stack.
     *
     * @param index The target slot index.
     * @param item The item to place.
     */
    public void setItemInBackpackSlot(int index, InventoryItem item) {
        backpackHandler.setItemAt(index, item);
    }

    /**
     * Merges a split item back into a target stack of the same type.
     *
     * @param targetItem The existing stack to merge into.
     * @param splitItem The new stack being dropped.
     */
    public void mergeSplitStack(InventoryItem targetItem, InventoryItem splitItem) {
        targetItem.addAmount(splitItem.getAmount());
        backpackHandler.refreshAccountItems();
    }

    public void mergeBackpackStacks(int fromIndex, int toIndex) {
        backpackHandler.mergeStacks(fromIndex, toIndex);
    }

    /**
     * Crafts an item and adds it to the backpack.
     *
     * @param item the item to be crafted
     * @param resources the resources required to craft the item
     */
    public void craftItem(InventoryItem item, Map<String, Integer> resources) {
        backpackHandler.craftItem(item, resources);
    }

    private void reset() {
        equipmentHandler.reset();
        backpackHandler.reset();
        Arrays.fill(quickUseSlots, null);
    }

    public List<InventoryItem> getBackpack() {
        return backpackHandler.getBackpack();
    }

    public InventoryItem[] getEquipped() {
        return equipmentHandler.getEquipped();
    }

    public String[] getQuickUseSlots() {
        return quickUseSlots;
    }

    /**
     * Fills the inventory with items.
     * Used to load the inventory from a save file.
     *
     * @param savedItems the list of saved items in string format
     */
    public void fillItems(List<String> savedItems) {
        reset();
        if (savedItems == null) return;

        for (String itemString : savedItems) {
            try {
                String[] parts = itemString.split(",");
                if (parts.length != 4) continue;
                String itemId = parts[0];
                int amount = Integer.parseInt(parts[1]);
                boolean isEquipped = parts[2].equals("1");
                int slotIndex = Integer.parseInt(parts[3]);

                InventoryItem item = new InventoryItem(itemId, amount);
                if (isEquipped) {
                    equipmentHandler.getEquipped()[slotIndex] = item;
                }
                else backpackHandler.setItemAt(slotIndex, item);
            } catch (Exception e) {
                Logger.getInstance().notify("Reading items from save file failed!", Message.ERROR);
            }
        }
        equipmentHandler.updateBonuses();
    }

    public void completeQuestFill(Map<String, Integer> itemRewards) {
        for (Map.Entry<String, Integer> entry : itemRewards.entrySet()) {
            InventoryItem item = new InventoryItem(entry.getKey(), entry.getValue());
            addItemToBackpack(item);
        }
    }

    /**
     * Checks if any quick-use slots reference items that no longer exist in the backpack and clears them.
     */
    private void checkQuickSlots() {
        for (int i = 0; i < quickUseSlots.length; i++) {
            String itemId = quickUseSlots[i];
            if (itemId != null) {
                boolean itemExists = backpackHandler.getBackpack().stream()
                        .filter(Objects::nonNull)
                        .anyMatch(item -> item.getItemId().equals(itemId));
                if (!itemExists) quickUseSlots[i] = null;
            }
        }
    }

    public boolean hasAndConsumeResources(Map<String, Integer> requiredItems, int requiredCoins, Player player) {
        if (player.getCoins() < requiredCoins) return false;
        if (!backpackHandler.consumeResourcesIfPresent(requiredItems)) return false;
        if (requiredCoins > 0) player.changeCoins(-requiredCoins);
        return true;
    }

    public void syncAccount() {
        backpackHandler.refreshAccountItems();
    }

}
