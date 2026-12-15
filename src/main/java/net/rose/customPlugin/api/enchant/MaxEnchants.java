package net.rose.customPlugin.api.enchant;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Puts every enchantment the item can take on it at its maximum level, and hides the enchantment glint.
 *
 * <p>Curses, Knockback, Lunge and Flame are skipped, and when two enchantments conflict (Sharpness/Smite, Infinity/Mending,
 * Loyalty/Riptide, Density/Breach...) the one listed first in {@link #PRIORITY} wins.
 */
public final class MaxEnchants {

    /** Preferred enchantments, in order. Anything the item can take that is not listed comes after these. */
    private static final List<String> PRIORITY = List.of(
            "sharpness", "density", "power", "impaling",
            "fire_aspect", "flame", "punch", "looting", "sweeping_edge",
            "wind_burst", "breach", "loyalty", "channeling",
            "efficiency", "unbreaking", "fortune", "infinity", "mending",
            // armor: Protection IV beats the other protections, Depth Strider beats Frost Walker
            "protection", "depth_strider");

    /**
     * Never added, even though the item could take them. Lunge would let every spear and weapon dash; Flame would set
     * everything a bow hits on fire.
     */
    private static final Set<String> SKIPPED = Set.of("knockback", "lunge", "flame");

    private MaxEnchants() {
    }

    public static void apply(ItemStack item) {
        apply(item, Set.of());
    }

    /** Like {@link #apply(ItemStack)}, but never adds the named enchantments (e.g. "fire_aspect"). */
    public static void apply(ItemStack item, Set<String> skip) {
        apply(item, skip, Map.of());
    }

    /**
     * Like {@link #apply(ItemStack, Set)}, but an enchantment named in {@code levels} (e.g. "wind_burst" -> 1) is
     * put on at that level instead of its maximum (never above its maximum).
     */
    public static void apply(ItemStack item, Set<String> skip, Map<String, Integer> levels) {
        Registry<Enchantment> registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT);

        Set<Enchantment> ordered = new LinkedHashSet<>();
        for (String name : PRIORITY) {
            Enchantment enchantment = registry.get(NamespacedKey.minecraft(name));
            if (enchantment != null) ordered.add(enchantment);
        }
        for (Enchantment enchantment : registry) {
            ordered.add(enchantment);
        }

        List<Enchantment> applied = new ArrayList<>();
        for (Enchantment enchantment : ordered) {
            String name = enchantment.getKey().getKey();
            if (name.endsWith("_curse") || SKIPPED.contains(name) || skip.contains(name)) continue;
            if (!enchantment.canEnchantItem(item)) continue;
            boolean conflicts = false;
            for (Enchantment other : applied) {
                if (enchantment.conflictsWith(other)) {
                    conflicts = true;
                    break;
                }
            }
            if (conflicts) continue;
            int level = Math.min(levels.getOrDefault(name, enchantment.getMaxLevel()), enchantment.getMaxLevel());
            item.addUnsafeEnchantment(enchantment, Math.max(1, level));
            applied.add(enchantment);
        }

        // The enchantments stay, but the item does not shimmer: weapons are recognized by their model instead.
        ItemMeta meta = item.getItemMeta();
        meta.setEnchantmentGlintOverride(false);
        item.setItemMeta(meta);
    }
}
