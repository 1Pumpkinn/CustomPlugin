package net.rose.customPlugin.api;

import net.rose.customPlugin.api.cooldown.CooldownBars;
import net.rose.customPlugin.api.damage.DeathMessages;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.function.Supplier;

/** The shared services a weapon's listener needs. Handed to {@link CustomWeapon#createListener(WeaponContext)}. */
public record WeaponContext(JavaPlugin plugin, CooldownBars cooldowns, DeathMessages deaths, OffhandRouter offhand,
                            LastUsedWeapons lastUsed, Supplier<List<CustomWeapon>> allWeapons) {

    /** The registered weapon this stack is, or null (also for null/air). Handy for entities that have no inventory tracking, like mannequins. */
    public CustomWeapon weaponOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        for (CustomWeapon weapon : allWeapons.get()) {
            if (weapon.isWeapon(stack)) return weapon;
        }
        return null;
    }
}
