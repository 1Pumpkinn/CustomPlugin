package net.rose.customplugin.feature.crate;

import org.bukkit.inventory.ItemStack;

/**
 * One thing a crate can give: the item (with everything on it), how likely it is compared to the others and its
 * rarity (null = work it out from the chance, see {@link Crate#rarityOf(CrateReward)}).
 */
public record CrateReward(ItemStack item, double weight, Rarity rarity) {

    public CrateReward {
        item = item.clone();
        weight = Math.max(0.0001, weight);
    }

    public CrateReward(ItemStack item, double weight) {
        this(item, weight, null);
    }

    @Override
    public ItemStack item() {
        return item.clone();
    }

    public CrateReward withWeight(double newWeight) {
        return new CrateReward(item, newWeight, rarity);
    }

    public CrateReward withRarity(Rarity newRarity) {
        return new CrateReward(item, weight, newRarity);
    }
}
