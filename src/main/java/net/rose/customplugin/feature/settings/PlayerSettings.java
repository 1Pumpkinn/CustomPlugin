package net.rose.customplugin.feature.settings;

import net.rose.customplugin.util.AsyncFiles;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.UUID;

/** Everyone's /settings choices, saved in settings.yml. */
public final class PlayerSettings {

    private final JavaPlugin plugin;
    private final File file;
    private final YamlConfiguration yaml;

    public PlayerSettings(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "settings.yml");
        this.yaml = YamlConfiguration.loadConfiguration(file);
    }

    public boolean get(UUID player, Setting setting) {
        return yaml.getBoolean(player + "." + setting.key(), setting.defaultValue());
    }

    public void set(UUID player, Setting setting, boolean value) {
        yaml.set(player + "." + setting.key(), value);
        AsyncFiles.write(plugin, file, yaml.saveToString());
    }
}
