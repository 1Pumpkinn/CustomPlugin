package net.rose.customplugin.feature.crate;

import org.bukkit.inventory.ItemStack;

/**
 * A guaranteed reward: on the player's {@code opens}-th opening of the crate (or on every {@code opens}-th one when
 * {@code repeat} is set) the prize is this item instead of a random roll.
 */
public record CrateGuarantee(int opens, boolean repeat, ItemStack item) {

    public CrateGuarantee {
        opens = Math.max(1, opens);
        item = item.clone();
    }

    @Override
    public ItemStack item() {
        return item.clone();
    }

    /** Whether this fires on the opening that brings the player's count of opens to {@code count}. */
    public boolean matches(int count) {
        return repeat ? count % opens == 0 : count == opens;
    }

    /** How many more openings until this fires, after {@code count} openings so far; -1 if it never fires again. */
    public int remaining(int count) {
        if (repeat) return opens - (count % opens);
        return count < opens ? opens - count : -1;
    }
}
