package net.rose.customplugin.api.enchant;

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
 * Applies every compatible enchantment at max level, without glint. Skips curses, Knockback, Lunge and Flame;
 * conflicts are resolved by {@link #PRIORITY}.
 */
public final class MaxEnchants {

    /** Preferred order; unlisted come after. */
    private static final List<String> PRIORITY = List.of(
            "sharpness", "density", "power", "impaling",
            "fire_aspect", "flame", "punch", "looting", "sweeping_edge",
            "wind_burst", "breach", "loyalty", "channeling",
            "efficiency", "unbreaking", "fortune", "infinity", "mending",
            // Protection over other protections, Depth Strider over Frost Walker
            "protection", "depth_strider");

    /** Never added: Lunge allows dashing, Flame ignites targets. */
    private static final Set<String> SKIPPED = Set.of("knockback", "lunge", "flame");

    private MaxEnchants() {
    }

    /** Applies max enchants, excluding {@code skip} and capping those in {@code levels}. */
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

        // no glint; weapons are identified by model
        ItemMeta meta = item.getItemMeta();
        meta.setEnchantmentGlintOverride(false);
        item.setItemMeta(meta);
    }
}
