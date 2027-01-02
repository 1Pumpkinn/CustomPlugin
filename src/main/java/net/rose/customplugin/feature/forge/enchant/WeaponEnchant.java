package net.rose.customplugin.feature.forge.enchant;

import net.rose.customplugin.api.enchant.CustomEnchant;
import net.rose.customplugin.api.enchant.EnchantRarity;
import net.rose.customplugin.api.enchant.EnchantTarget;
import net.rose.customplugin.api.registry.Customs;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/** An enchant for any weapon: the vanilla weapon types, and custom weapons built on other items (e.g. pickaxes). */
abstract class WeaponEnchant extends CustomEnchant {

    private final Customs customs;

    WeaponEnchant(Customs customs, String id, String displayName, EnchantRarity rarity, int maxLevel) {
        super(id, displayName, rarity, maxLevel,
                EnchantTarget.SWORD, EnchantTarget.AXE, EnchantTarget.SPEAR, EnchantTarget.MACE,
                EnchantTarget.TRIDENT, EnchantTarget.BOW, EnchantTarget.CROSSBOW);
        this.customs = customs;
    }

    @Override
    public boolean canEnchant(ItemStack item) {
        if (super.canEnchant(item)) return true;
        Material type = item.getType();
        // custom armor, hats and food are not weapons
        return customs.identify(item) != null && !EnchantTarget.ARMOR.matches(type)
                && type != Material.PLAYER_HEAD && !type.isEdible();
    }
}
