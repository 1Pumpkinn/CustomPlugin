package net.rose.customPlugin.crate;

import org.bukkit.inventory.ItemStack;

/** One thing a crate can give: the item (with everything on it) and how likely it is compared to the others. */
public record CrateReward(ItemStack item, double weight) {

    public CrateReward {
        item = item.clone();
        weight = Math.max(0.0001, weight);
    }

    @Override
    public ItemStack item() {
        return item.clone();
    }

    public CrateReward withWeight(double newWeight) {
        return new CrateReward(item, newWeight);
    }
}
