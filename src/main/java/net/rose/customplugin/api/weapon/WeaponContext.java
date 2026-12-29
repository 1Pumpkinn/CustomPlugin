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

/** The shared services a weapon's listener needs. Handed to {@link CustomWeapon#createListener(WeaponContext)}. */
public record WeaponContext(JavaPlugin plugin, CooldownBars cooldowns, DeathMessages deaths, OffhandRouter offhand,
                            LastUsedWeapons lastUsed, WeaponRegistry registry, Customs customs, GlowTeams glow,
                            List<Runnable> shutdownHooks) {

    /**
     * Runs {@code hook} when the plugin stops. Call it from {@link CustomWeapon#createListener} for every helper that has
     * something running (tasks, displays, effects), for example {@code context.onDisable(effects::removeAll)}, instead of
     * keeping the helper in a field just to reach it from {@link CustomWeapon#onDisable()}. A hook that fails does not
     * stop the others.
     */
    public void onDisable(Runnable hook) {
        shutdownHooks.add(hook);
    }

    /** The registered weapon this stack is, or null (also for null/air). Handy for entities that have no inventory tracking, like mannequins. */
    @Nullable
    public CustomWeapon weaponOf(@Nullable ItemStack stack) {
        return registry.weaponOf(stack);
    }
}
