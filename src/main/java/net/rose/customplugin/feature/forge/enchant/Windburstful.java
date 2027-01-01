package net.rose.customplugin.feature.forge.enchant;

import net.rose.customplugin.api.enchant.CustomEnchant;
import net.rose.customplugin.api.enchant.EnchantRarity;
import net.rose.customplugin.api.enchant.EnchantTarget;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/** Common, any weapon: puts vanilla Wind Burst I to III on it. */
public final class Windburstful extends CustomEnchant {

    /** The Wind Burst level the item had before, so a reforge can put it back. */
    private final NamespacedKey previousKey;

    public Windburstful(JavaPlugin plugin) {
        super("windburstful", "Windburstful", EnchantRarity.COMMON, 3,
                EnchantTarget.SWORD, EnchantTarget.AXE, EnchantTarget.SPEAR, EnchantTarget.MACE,
                EnchantTarget.TRIDENT, EnchantTarget.BOW, EnchantTarget.CROSSBOW);
        this.previousKey = new NamespacedKey(plugin, "windburstful_previous");
    }

    @Override
    public void onApply(ItemStack item, int level) {
        int previous = item.getEnchantmentLevel(Enchantment.WIND_BURST);
        item.editMeta(meta -> meta.getPersistentDataContainer()
                .set(previousKey, PersistentDataType.INTEGER, previous));
        // never lowers what the weapon already had
        if (level > previous) item.addUnsafeEnchantment(Enchantment.WIND_BURST, level);
    }

    @Override
    public void onRemove(ItemStack item) {
        if (!item.hasItemMeta()) return;
        Integer previous = item.getItemMeta().getPersistentDataContainer()
                .get(previousKey, PersistentDataType.INTEGER);
        if (previous == null) return;

        item.editMeta(meta -> meta.getPersistentDataContainer().remove(previousKey));
        if (previous > 0) item.addUnsafeEnchantment(Enchantment.WIND_BURST, previous);
        else item.removeEnchantment(Enchantment.WIND_BURST);
    }
}
