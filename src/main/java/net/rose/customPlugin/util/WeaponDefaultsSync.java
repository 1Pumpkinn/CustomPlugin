package net.rose.customPlugin.util;

import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponManager;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Carries a changed default into the server's config.yml. The plugin's default tier, price and points for every
 * weapon are remembered in weapon-defaults.yml. When an update changes one of them, the server's value follows it
 * only if it still equals the old default, so a value the server owner chose is never overwritten. Run once at
 * startup, after the weapons are registered. The first start after this was added has nothing to compare with, so it
 * only records the defaults.
 */
public final class WeaponDefaultsSync {

    private static final String[] FIELDS = {"tier", "price", "points"};

    private WeaponDefaultsSync() {
    }

    public static void run(JavaPlugin plugin, WeaponManager weapons) {
        File file = new File(plugin.getDataFolder(), "weapon-defaults.yml");
        YamlConfiguration recorded = YamlConfiguration.loadConfiguration(file);
        YamlConfiguration jar = jarConfig(plugin);
        FileConfiguration config = plugin.getConfig();

        boolean configChanged = false;
        for (CustomWeapon weapon : weapons.all()) {
            for (String field : FIELDS) {
                String path = "weapons." + weapon.id() + "." + field;
                Integer current = defaultOf(jar, weapon, field, path);
                if (current == null) continue;

                if (recorded.isSet(path)) {
                    int before = recorded.getInt(path);
                    if (before != current && config.isSet(path) && config.getInt(path) == before) {
                        config.set(path, current);
                        configChanged = true;
                        plugin.getLogger().info("Default " + field + " of " + weapon.id() + " changed from " + before
                                + " to " + current + ": config.yml follows it.");
                    }
                }
                recorded.set(path, current);
            }
        }

        if (configChanged) plugin.saveConfig();
        try {
            recorded.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save weapon-defaults.yml: " + e.getMessage());
        }
    }

    private static Integer defaultOf(YamlConfiguration jar, CustomWeapon weapon, String field, String path) {
        if (jar.isSet(path)) return jar.getInt(path);
        return switch (field) {
            case "tier" -> weapon.defaultTier();
            case "price" -> weapon.defaultPrice();
            default -> null;
        };
    }

    private static YamlConfiguration jarConfig(JavaPlugin plugin) {
        InputStream stream = plugin.getResource("config.yml");
        if (stream == null) return new YamlConfiguration();
        return YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
    }
}
