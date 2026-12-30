package net.rose.customplugin.api.weapon;

import net.rose.customplugin.api.OffhandRouter;
import net.rose.customplugin.api.cooldown.CooldownBars;
import net.rose.customplugin.api.damage.DeathMessages;
import net.rose.customplugin.api.glow.GlowTeams;
import net.rose.customplugin.api.registry.Customs;
import net.rose.customplugin.api.registry.WeaponRegistry;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Services for weapon listeners. */
public record WeaponContext(JavaPlugin plugin, CooldownBars cooldowns, DeathMessages deaths, OffhandRouter offhand,
                            LastUsedWeapons lastUsed, WeaponRegistry registry, Customs customs, GlowTeams glow,
                            List<Runnable> shutdownHooks) {

    /** Runs on plugin stop; use for tasks and displays. Failures don't stop other hooks. */
    public void onDisable(Runnable hook) {
        shutdownHooks.add(hook);
    }

    /** Weapon for this stack, or null. */
    @Nullable
    public CustomWeapon weaponOf(@Nullable ItemStack stack) {
        return registry.weaponOf(stack);
    }
}
