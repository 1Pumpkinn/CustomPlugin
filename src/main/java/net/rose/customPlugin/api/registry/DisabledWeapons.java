package net.rose.customPlugin.api.registry;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * The weapons an admin switched off with {@code /customweapon disable <weapon>}. A disabled weapon is no longer sold in
 * the shop, fished up, or handed out as a contract / event / supply drop reward. Weapons that already exist are
 * disabled too: they can't be used for their abilities, passives or attacks, and a worn one is taken off (this goes
 * through the weapon limit, see {@code WeaponLimit}). /weapon can still give one. The list is kept in {@code disabled-weapons.yml} so it survives restarts.
 */
public final class DisabledWeapons {

    private final JavaPlugin plugin;
    private final File file;
    private final Set<String> disabled = new TreeSet<>();

    public DisabledWeapons(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "disabled-weapons.yml");
        load();
    }

    public boolean isDisabled(String id) {
        return id != null && disabled.contains(id.toLowerCase(Locale.ROOT));
    }

    /** @return false if it was already disabled */
    public boolean disable(String id) {
        boolean changed = disabled.add(id.toLowerCase(Locale.ROOT));
        if (changed) save();
        return changed;
    }

    /** @return false if it was not disabled */
    public boolean enable(String id) {
        boolean changed = disabled.remove(id.toLowerCase(Locale.ROOT));
        if (changed) save();
        return changed;
    }

    public Set<String> all() {
        return Collections.unmodifiableSet(disabled);
    }

    private void load() {
        disabled.clear();
        if (!file.exists()) return;
        for (String id : YamlConfiguration.loadConfiguration(file).getStringList("disabled")) {
            disabled.add(id.toLowerCase(Locale.ROOT));
        }
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("disabled", disabled.stream().toList());
        try {
            plugin.getDataFolder().mkdirs();
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save disabled-weapons.yml: " + e.getMessage());
        }
    }
}
