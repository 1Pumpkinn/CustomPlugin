package net.rose.customplugin.feature.events.advent;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.FoodProperties;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * Peppermint Candy: a cookie underneath with its own model, that can be eaten at any hunger level. Eating it gives
 * Resistance II for 2 minutes (see {@link PeppermintCandyListener}). It comes from the advent calendar.
 */
public final class PeppermintCandy {

    public static final int RESISTANCE_TICKS = 2 * 60 * 20;

    /** Resistance II. */
    public static final int RESISTANCE_AMPLIFIER = 1;

    private final NamespacedKey key;

    public PeppermintCandy(JavaPlugin plugin) {
        this.key = new NamespacedKey(plugin, "peppermint_candy");
    }

    public ItemStack create() {
        return create(1);
    }

    public ItemStack create(int amount) {
        ItemStack item = new ItemStack(Material.COOKIE, amount);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Peppermint Candy", NamedTextColor.RED).decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("Eat for Resistance II (2:00)", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("From the Advent Calendar", NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false)));
        meta.setItemModel(key); // resource pack model: customplugin:peppermint_candy
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        item.setData(DataComponentTypes.FOOD, FoodProperties.food().nutrition(1).saturation(0.5f).canAlwaysEat(true).build());
        return item;
    }

    public boolean isCandy(ItemStack item) {
        if (item == null || item.getType() != Material.COOKIE || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }
}
