package net.rose.customplugin.feature.forge.enchant;

import net.rose.customplugin.api.enchant.CustomEnchant;
import net.rose.customplugin.api.enchant.EnchantRarity;
import net.rose.customplugin.api.enchant.EnchantStorage;
import net.rose.customplugin.api.enchant.EnchantTarget;
import net.rose.customplugin.api.registry.WeaponRegistry;
import net.rose.customplugin.api.weapon.CustomWeapon;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/** Common, anything with a cooldown (custom weapons and armor, and all maces): 1s shorter per level. */
public final class ReducedTime extends CustomEnchant {

    private static final long MS_PER_LEVEL = 1_000;

    private final WeaponRegistry weapons;

    public ReducedTime(WeaponRegistry weapons) {
        // the target only covers plain maces; custom items are matched in canEnchant
        super("reduced_time", "Reduced Time", EnchantRarity.COMMON, 5, EnchantTarget.MACE);
        this.weapons = weapons;
    }

    @Override
    public boolean canEnchant(ItemStack item) {
        if (item.getType() == Material.MACE) return true; // the hit cooldown
        CustomWeapon weapon = weapons.weaponOf(item);
        return weapon != null && weapon.hasCooldown();
    }

    /** Milliseconds this item takes off its cooldowns. */
    public long reductionMs(EnchantStorage storage, ItemStack item) {
        return storage.level(item, this) * MS_PER_LEVEL;
    }
}
