package net.rose.customplugin.feature.forge.enchant;

import net.rose.customplugin.api.enchant.CustomEnchant;
import net.rose.customplugin.api.enchant.EnchantRarity;
import net.rose.customplugin.api.enchant.EnchantTarget;

/** Legendary, maces: no hit cooldown. The effect is in {@code MaceHitCooldown}. */
public final class Limitless extends CustomEnchant {

    public Limitless() {
        super("limitless", "Limitless", EnchantRarity.LEGENDARY, 1, EnchantTarget.MACE);
    }
}
