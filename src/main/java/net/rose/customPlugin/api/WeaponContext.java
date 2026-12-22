package net.rose.customPlugin.api;

import net.rose.customPlugin.api.cooldown.CooldownBars;
import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.glow.GlowTeams;
import net.rose.customPlugin.api.registry.Customs;
import net.rose.customPlugin.api.registry.WeaponRegistry;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;

/** The shared services a weapon's listener needs. Handed to {@link CustomWeapon#createListener(WeaponContext)}. */
public record WeaponContext(JavaPlugin plugin, CooldownBars cooldowns, DeathMessages deaths, OffhandRouter offhand,
                            LastUsedWeapons lastUsed, WeaponRegistry registry, Customs customs, GlowTeams glow) {

    /** The registered weapon this stack is, or null (also for null/air). Handy for entities that have no inventory tracking, like mannequins. */
    @Nullable
    public CustomWeapon weaponOf(@Nullable ItemStack stack) {
        return registry.weaponOf(stack);
    }
}
