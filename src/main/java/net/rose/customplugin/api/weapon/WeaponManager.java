package net.rose.customplugin.api.weapon;

import net.rose.customplugin.api.OffhandRouter;
import net.rose.customplugin.api.cooldown.CooldownBars;
import net.rose.customplugin.api.damage.DeathMessages;
import net.rose.customplugin.api.glow.GlowTeams;
import net.rose.customplugin.api.registry.Customs;
import net.rose.customplugin.api.registry.WeaponRegistry;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Registers {@link CustomWeapon}s: {@link WeaponRegistry}, {@link Customs}, weapons.yml defaults and listener.
 * Register before anything that scans weapons (beacon, shop).
 */
public final class WeaponManager {

    private final JavaPlugin plugin;
    private final Customs customs;
    private final WeaponRegistry registry;
    private final WeaponContext context;
    private final OffhandRouter offhandRouter = new OffhandRouter();
    private final LastUsedWeapons lastUsed = new LastUsedWeapons();
    private final List<CustomWeapon> weapons = new ArrayList<>();
    /** Shutdown hooks. */
    private final List<Runnable> shutdownHooks = new ArrayList<>();
    private boolean configDirty;

    public WeaponManager(JavaPlugin plugin, Customs customs, WeaponRegistry registry,
                         CooldownBars cooldowns, DeathMessages deaths, GlowTeams glow) {
        this.plugin = plugin;
        this.customs = customs;
        this.registry = registry;
        this.context = new WeaponContext(plugin, cooldowns, deaths, offhandRouter, lastUsed, registry, customs, glow,
                shutdownHooks);
        plugin.getServer().getPluginManager().registerEvents(lastUsed, plugin);
    }

    /** Registers and returns the weapon. */
    public <T extends CustomWeapon> T register(T weapon) {
        String id = weapon.id();
        if (!id.equals(id.toLowerCase(Locale.ROOT)) || id.isBlank() || id.contains(" ")) {
            throw new IllegalArgumentException("Weapon id must be lower case with no spaces: '" + id + "'");
        }
        if (registry.has(id)) {
            throw new IllegalArgumentException("A weapon with the id '" + id + "' is already registered");
        }

        customs.register(weapon.key(), id, weapon.displayName(), weapon.color());
        context.deaths().register(weapon.key().getKey(), weapon.displayName(), weapon.color(), weapon.deathMessages());
        registry.register(weapon);
        fillConfigDefaults(weapon);

        Listener listener = weapon.createListener(context);
        if (listener != null) {
            plugin.getServer().getPluginManager().registerEvents(listener, plugin);
        }
        weapons.add(weapon);
        return weapon;
    }

    /** F key router. */
    public OffhandRouter offhandRouter() {
        return offhandRouter;
    }

    /** Last used weapons. */
    public LastUsedWeapons lastUsed() {
        return lastUsed;
    }

    /** All weapons in order. */
    public List<CustomWeapon> all() {
        return Collections.unmodifiableList(weapons);
    }

    /** Weapon by id, or null. */
    @Nullable
    public CustomWeapon byId(String id) {
        for (CustomWeapon weapon : weapons) {
            if (weapon.id().equals(id)) return weapon;
        }
        return null;
    }

    /** Shuts down weapons; failures don't stop others. */
    public void shutdown() {
        for (Runnable hook : shutdownHooks) {
            try {
                hook.run();
            } catch (RuntimeException e) {
                plugin.getLogger().warning("A weapon shutdown hook failed: " + e);
            }
        }
        shutdownHooks.clear();
        for (CustomWeapon weapon : weapons) {
            try {
                weapon.onDisable();
            } catch (RuntimeException e) {
                plugin.getLogger().warning("Could not shut down " + weapon.id() + ": " + e);
            }
        }
    }

    /** Adds missing defaults to weapons.yml without overwriting, then saves. */
    public void installConfigDefaults() {
        for (CustomWeapon weapon : weapons) fillConfigDefaults(weapon);
        if (configDirty) {
            plugin.saveConfig();
            configDirty = false;
        }
    }

    /** Fills missing values in memory. */
    private void fillConfigDefaults(CustomWeapon weapon) {
        FileConfiguration config = plugin.getConfig();
        String base = "weapons." + weapon.id();
        if (!config.isSet(base + ".tier")) {
            config.set(base + ".tier", weapon.defaultTier());
            configDirty = true;
        }
        if (!config.isSet(base + ".price")) {
            config.set(base + ".price", weapon.defaultPrice());
            configDirty = true;
        }
        if (weapon.defaultPoints() >= 0 && !config.isSet(base + ".points")) {
            config.set(base + ".points", weapon.defaultPoints());
            configDirty = true;
        }
    }
}