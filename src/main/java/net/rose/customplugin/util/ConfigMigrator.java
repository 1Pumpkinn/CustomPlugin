package net.rose.customplugin.util;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Upgrades an older config layout. Every config file is backed up, fresh files are written and the server owner's
 * values are carried over into them. Versions 4 and 5 only moved settings between files, so their paths are unchanged.
 * Versions below 3 used different paths for weapon tiers and prices.
 */
public final class ConfigMigrator {

    public static final int CURRENT_VERSION = 5;

    /** The files version 4 had besides config.yml. */
    private static final List<String> VERSION_4_FILES = List.of(
            "weapons.yml", "shop.yml", "combat.yml", "events.yml", "advent.yml", "contracts.yml", "prestige.yml");

    private static final String OLD_PACK_PROMPT = "net.rose.customplugin.CustomPlugin weapon textures";

    private static final Set<String> SHOP_NON_WEAPON_KEYS = Set.of("default-price");

    private ConfigMigrator() {
    }

    public static void run(JavaPlugin plugin) {
        // Only config.yml here: the other files are created after the version check, so an upgrade can tell the
        // owner's files from fresh ones.
        File file = new File(plugin.getDataFolder(), "config.yml");
        if (!file.exists()) {
            plugin.saveDefaultConfig();
            return;
        }
        // Read the raw file, without the defaults that come with the jar.
        YamlConfiguration old = YamlConfiguration.loadConfiguration(file);
        int oldVersion = old.getInt("config-version", 1);
        if (oldVersion >= CURRENT_VERSION) {
            plugin.saveDefaultConfig();
            return;
        }

        File backup;
        try {
            backup = ConfigFiles.backup(plugin);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not back up the old config files, leaving them as they are: " + e.getMessage());
            plugin.saveDefaultConfig();
            return;
        }

        Map<String, Object> carried = new LinkedHashMap<>();
        carry(old, carried);
        if (oldVersion >= 4) {
            for (String name : VERSION_4_FILES) {
                File split = new File(plugin.getDataFolder(), name);
                if (split.exists()) carry(YamlConfiguration.loadConfiguration(split), carried);
            }
        }
        carried.remove("resource-pack.prompt", OLD_PACK_PROMPT);

        ConfigFiles.installAll(plugin);
        plugin.reloadConfig();
        FileConfiguration config = plugin.getConfig();

        for (Map.Entry<String, Object> entry : carried.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (key.startsWith("weapon-limit.weapon-tiers.")) {
                config.set("weapons." + key.substring("weapon-limit.weapon-tiers.".length()) + ".tier", value);
            } else if (key.startsWith("shop.weapon-prices.")) {
                config.set("weapons." + key.substring("shop.weapon-prices.".length()) + ".price", value);
            } else if (key.startsWith("shop.") && key.indexOf('.', 5) < 0 && !SHOP_NON_WEAPON_KEYS.contains(key.substring(5))) {
                config.set("weapons." + key.substring(5) + ".price", value); // old "shop.<id>: price"
            } else if (!key.equals("config-version") && (oldVersion >= 3 || config.contains(key))) {
                config.set(key, value);
            }
        }
        config.set("config-version", CURRENT_VERSION);
        plugin.saveConfig();
        plugin.getLogger().info("Upgraded the config to version " + CURRENT_VERSION
                + " (the old files are saved in " + backup.getName() + ").");
    }

    private static void carry(YamlConfiguration from, Map<String, Object> into) {
        for (String key : from.getKeys(true)) {
            if (!from.isConfigurationSection(key)) into.put(key, from.get(key));
        }
    }
}
