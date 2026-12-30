package net.rose.customplugin.api.registry;

import net.rose.customplugin.util.AsyncFiles;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Weapons disabled with {@code /customweapon disable}: not sold, fished or rewarded, and existing copies don't
 * work (via {@code WeaponLimit}). /weapon still gives them. Saved in {@code disabled-weapons.yml}.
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
        AsyncFiles.write(plugin, file, yaml.saveToString());
    }
}
