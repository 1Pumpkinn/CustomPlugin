package net.rose.customplugin.api.enchant;

import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Rolls forge enchants: how many (1 to {@value #MAX_ENCHANTS}, equally likely), then for each one its rarity
 * (by {@link EnchantRarity#weight()}), the enchant within that rarity and its level (both equally likely).
 * No enchant is rolled twice. A rarity with nothing left for the item is left out, and the others keep their
 * relative odds.
 */
public final class EnchantRoller {

    public static final int MAX_ENCHANTS = 3;

    private final EnchantRegistry registry;
    private final RandomGenerator random;

    public EnchantRoller(EnchantRegistry registry, RandomGenerator random) {
        this.registry = registry;
        this.random = random;
    }

    /** Empty if no enchant fits the item; shorter than the rolled count if too few fit. */
    public List<RolledEnchant> roll(ItemStack item) {
        Map<EnchantRarity, List<CustomEnchant>> pool = new EnumMap<>(EnchantRarity.class);
        for (CustomEnchant enchant : registry.applicableTo(item)) {
            pool.computeIfAbsent(enchant.rarity(), rarity -> new ArrayList<>()).add(enchant);
        }

        int count = 1 + random.nextInt(MAX_ENCHANTS);
        List<RolledEnchant> rolled = new ArrayList<>(count);
        while (rolled.size() < count && !pool.isEmpty()) {
            EnchantRarity rarity = rollRarity(pool);
            List<CustomEnchant> choices = pool.get(rarity);
            CustomEnchant enchant = choices.remove(random.nextInt(choices.size()));
            if (choices.isEmpty()) pool.remove(rarity);
            rolled.add(new RolledEnchant(enchant, 1 + random.nextInt(enchant.maxLevel())));
        }
        return List.copyOf(rolled);
    }

    /** Weighted pick among the rarities that still have enchants. */
    private EnchantRarity rollRarity(Map<EnchantRarity, List<CustomEnchant>> pool) {
        int total = pool.keySet().stream().mapToInt(EnchantRarity::weight).sum();
        int roll = random.nextInt(total);
        for (EnchantRarity rarity : pool.keySet()) {
            roll -= rarity.weight();
            if (roll < 0) return rarity;
        }
        throw new IllegalStateException("No rarity rolled");
    }
}
