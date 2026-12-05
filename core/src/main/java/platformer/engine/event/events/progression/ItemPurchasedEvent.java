package platformer.engine.event.events.progression;

import platformer.engine.event.Event;
import platformer.gameplay.inventory.item.ShopItem;

/**
 * An event published when a player successfully buys an item from a shop.
 *
 * @param purchasedItem The ShopItem that was bought.
 * @param quantity The quantity purchased.
 */
public record ItemPurchasedEvent(ShopItem purchasedItem, int quantity) implements Event {}