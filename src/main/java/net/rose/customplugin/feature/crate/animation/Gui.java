package net.rose.customplugin.feature.crate.animation;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** Small helpers for building the crate screens. */
public final class Gui {

    private Gui() {
    }

    public static ItemStack named(Material material, Component name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(name.decoration(TextDecoration.ITALIC, false));
        item.setItemMeta(meta);
        return item;
    }

    /** A pane with no name, to fill space. */
    public static ItemStack pane(Material material) {
        return named(material, Component.text(" "));
    }

    public static void fill(Inventory inventory, ItemStack item) {
        for (int slot = 0; slot < inventory.getSize(); slot++) inventory.setItem(slot, item);
    }

    /** The item with an enchantment glint, so it stands out among the others. */
    public static ItemStack glowing(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.setEnchantmentGlintOverride(true);
        item.setItemMeta(meta);
        return item;
    }
}
