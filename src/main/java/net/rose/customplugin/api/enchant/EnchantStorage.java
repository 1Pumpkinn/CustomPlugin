package net.rose.customplugin.api.enchant;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Reads and writes the forge enchants on an item. They are saved as {@code id:level,id:level} and shown at the end of
 * the lore. Enchants that are no longer registered stay saved but are not shown or returned.
 */
public final class EnchantStorage {

    private final EnchantRegistry registry;
    private final NamespacedKey enchantsKey;
    /** How many lore lines at the end are ours, so they can be replaced. */
    private final NamespacedKey linesKey;

    public EnchantStorage(JavaPlugin plugin, EnchantRegistry registry) {
        this.registry = registry;
        this.enchantsKey = new NamespacedKey(plugin, "forge_enchants");
        this.linesKey = new NamespacedKey(plugin, "forge_lore_lines");
    }

    /** The registered enchants on the item. */
    public List<RolledEnchant> get(@Nullable ItemStack item) {
        List<RolledEnchant> found = new ArrayList<>();
        saved(item).forEach((id, level) -> {
            CustomEnchant enchant = registry.byId(id);
            // clamped in case the max level was lowered since the roll
            if (enchant != null) found.add(new RolledEnchant(enchant, Math.clamp(level, 1, enchant.maxLevel())));
        });
        return found;
    }

    /** Level of the enchant on the item, 0 if it isn't on it. For enchant listeners. */
    public int level(@Nullable ItemStack item, CustomEnchant enchant) {
        Integer level = saved(item).get(enchant.id());
        return level == null ? 0 : Math.clamp(level, 1, enchant.maxLevel());
    }

    /** Replaces the item's forge enchants and updates its lore. An empty list removes them. */
    public void set(ItemStack item, List<RolledEnchant> enchants) {
        List<Component> base = baseLore(item);
        for (RolledEnchant old : get(item)) old.enchant().onRemove(item);
        String value = enchants.stream()
                .map(rolled -> rolled.enchant().id() + ":" + rolled.level())
                .collect(Collectors.joining(","));
        item.editMeta(meta -> {
            PersistentDataContainer data = meta.getPersistentDataContainer();
            if (value.isEmpty()) data.remove(enchantsKey);
            else data.set(enchantsKey, PersistentDataType.STRING, value);
        });
        for (RolledEnchant rolled : enchants) rolled.enchant().onApply(item, rolled.level());
        applyLore(item, base);
    }

    /**
     * Sets the lore to {@code base} followed by the item's enchant lines. Use this instead of setting lore directly on
     * an item that may be enchanted. True if the item changed.
     */
    public boolean applyLore(ItemStack item, @Nullable List<Component> base) {
        if (item.isEmpty()) return false;

        List<Component> lines = new ArrayList<>();
        for (RolledEnchant rolled : get(item)) lines.add(line(rolled));
        if (!lines.isEmpty()) lines.addFirst(Component.empty()); // gap under the abilities

        List<Component> lore = new ArrayList<>();
        if (base != null) lore.addAll(base);
        lore.addAll(lines);
        List<Component> wanted = lore.isEmpty() ? null : lore;

        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer data = meta.getPersistentDataContainer();
        int previous = data.getOrDefault(linesKey, PersistentDataType.INTEGER, 0);
        if (previous == lines.size() && Objects.equals(meta.lore(), wanted)) return false;

        if (lines.isEmpty()) data.remove(linesKey);
        else data.set(linesKey, PersistentDataType.INTEGER, lines.size());
        meta.lore(wanted);
        item.setItemMeta(meta);
        return true;
    }

    /** The lore without the enchant lines. */
    private List<Component> baseLore(ItemStack item) {
        List<Component> lore = item.lore();
        if (lore == null) return List.of();
        int ours = item.getItemMeta().getPersistentDataContainer()
                .getOrDefault(linesKey, PersistentDataType.INTEGER, 0);
        return List.copyOf(lore.subList(0, Math.max(0, lore.size() - ours)));
    }

    /** Saved ids and levels, in rolled order. */
    private Map<String, Integer> saved(@Nullable ItemStack item) {
        Map<String, Integer> saved = new LinkedHashMap<>();
        if (item == null || item.isEmpty() || !item.hasItemMeta()) return saved;
        String value = item.getItemMeta().getPersistentDataContainer().get(enchantsKey, PersistentDataType.STRING);
        if (value == null) return saved;
        for (String entry : value.split(",")) {
            String[] parts = entry.split(":");
            if (parts.length != 2) continue;
            try {
                saved.put(parts[0], Integer.parseInt(parts[1]));
            } catch (NumberFormatException ignored) {
                // a broken entry is skipped
            }
        }
        return saved;
    }

    private static Component line(RolledEnchant rolled) {
        CustomEnchant enchant = rolled.enchant();
        String text = enchant.displayName();
        if (enchant.maxLevel() > 1) text += " " + roman(rolled.level());
        return Component.text(text, enchant.rarity().color()).decoration(TextDecoration.ITALIC, false);
    }

    private static String roman(int number) {
        String[] numerals = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
        int[] values = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            while (number >= values[i]) {
                out.append(numerals[i]);
                number -= values[i];
            }
        }
        return out.toString();
    }
}
