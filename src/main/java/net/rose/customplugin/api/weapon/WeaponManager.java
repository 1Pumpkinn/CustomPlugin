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
 * Registers {@link CustomWeapon}s. One call does everything a new weapon needs:
 * <ol>
 *   <li>/weapon command, shop and lore refresher ({@link WeaponRegistry});</li>
 *   <li>weapon limit, custom-weapon death notice, dropped-item beacon ({@link Customs});</li>
 *   <li>the weapon's {@code weapons.<id>} defaults (tier, price, points) in weapons.yml for whatever the server does not set;</li>
 *   <li>the weapon's listener, if it has one.</li>
 * </ol>
 * Register weapons in onEnable before anything that scans for them (the dropped-item beacon, the shop).
 */
public final class WeaponManager {

    private final JavaPlugin plugin;
    private final Customs customs;
    private final WeaponRegistry registry;
    private final WeaponContext context;
    private final OffhandRouter offhandRouter = new OffhandRouter();
    private final LastUsedWeapons lastUsed = new LastUsedWeapons();
    private final List<CustomWeapon> weapons = new ArrayList<>();
    /** What weapons asked to run when the plugin stops, see {@link WeaponContext#onDisable}. */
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

    /** Wires the weapon in everywhere. Returns it, so {@code HuntersBow bow = weapons.register(new HuntersBow(this))} works. */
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

    /** Routes the offhand key between the weapon in the main hand and the one in the offhand. */
    public OffhandRouter offhandRouter() {
        return offhandRouter;
    }

    /** Which custom weapon each player used last (for the Mimic Wand). */
    public LastUsedWeapons lastUsed() {
        return lastUsed;
    }

    /** Every weapon registered through this manager, in registration order. */
    public List<CustomWeapon> all() {
        return Collections.unmodifiableList(weapons);
    }

    /** The registered weapon with this id, or null. */
    @Nullable
    public CustomWeapon byId(String id) {
        for (CustomWeapon weapon : weapons) {
            if (weapon.id().equals(id)) return weapon;
        }
        return null;
    }

    /** Call from onDisable: lets each weapon end what it has running. One weapon failing does not stop the others. */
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

    /**
     * Makes weapons.yml a copy of the weapons' own defaults, for every value it does not have yet: values already in the
     * file (the server owner's, or an earlier copy of the defaults) are never touched. Saves once if anything was added.
     */
    public void installConfigDefaults() {
        for (CustomWeapon weapon : weapons) fillConfigDefaults(weapon);
        if (configDirty) {
            plugin.saveConfig();
            configDirty = false;
        }
    }

    /** Sets the weapon's missing tier, price and points in memory (the caller saves). */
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