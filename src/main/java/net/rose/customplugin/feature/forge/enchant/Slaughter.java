package net.rose.customplugin.feature.forge.enchant;

import net.rose.customplugin.api.enchant.EnchantRarity;
import net.rose.customplugin.api.enchant.EnchantStorage;
import net.rose.customplugin.api.registry.Customs;
import org.bukkit.inventory.ItemStack;

/** Common, any weapon: one extra Kill Token per kill (2 instead of 1). */
public final class Slaughter extends WeaponEnchant {

    public Slaughter(Customs customs) {
        super(customs, "slaughter", "Slaughter", EnchantRarity.COMMON, 1);
    }

    /** Extra tokens for a kill made with this weapon. */
    public int bonusTokens(EnchantStorage storage, ItemStack weapon) {
        return storage.level(weapon, this);
    }
}
