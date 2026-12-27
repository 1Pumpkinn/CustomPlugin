package net.rose.customplugin.feature.shop;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/**
 * Called by {@link ShopMenu} after a player has bought something with kill tokens (the tokens are taken and the item
 * is in their inventory). The daily contracts listen for it; nothing here can be cancelled.
 */
public final class WeaponPurchaseEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final String weaponId;
    private final int tier;
    private final int price;

    public WeaponPurchaseEvent(Player player, String weaponId, int tier, int price) {
        this.player = player;
        this.weaponId = weaponId;
        this.tier = tier;
        this.price = price;
    }

    public Player player() {
        return player;
    }

    /** The registered id of what was bought (the /weapon name). */
    public String weaponId() {
        return weaponId;
    }

    public int tier() {
        return tier;
    }

    /** Kill tokens it cost. */
    public int price() {
        return price;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
