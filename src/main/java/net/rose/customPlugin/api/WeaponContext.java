package net.rose.customPlugin.api;

import net.rose.customPlugin.api.cooldown.CooldownBars;
import net.rose.customPlugin.api.damage.DeathMessages;
import org.bukkit.plugin.java.JavaPlugin;

/** The shared services a weapon's listener needs. Handed to {@link CustomWeapon#createListener(WeaponContext)}. */
public record WeaponContext(JavaPlugin plugin, CooldownBars cooldowns, DeathMessages deaths, OffhandRouter offhand,
                            LastUsedWeapons lastUsed, java.util.function.Supplier<java.util.List<CustomWeapon>> allWeapons) {

    /** The registered weapon this stack is, or null (also for null/air). Handy for entities that have no inventory tracking, like mannequins. */
    public CustomWeapon weaponOf(org.bukkit.inventory.ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        for (CustomWeapon weapon : allWeapons.get()) {
            if (weapon.isWeapon(stack)) return weapon;
        }
        return null;
    }
}
