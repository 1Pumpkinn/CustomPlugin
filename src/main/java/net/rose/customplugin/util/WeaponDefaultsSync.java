package net.rose.customplugin.util;

import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponManager;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;

/**
 * Carries a changed default into the server's weapons.yml. The default tier, price and points of every weapon live in
 * the weapon's own settings ({@link CustomWeapon#defaultTier()} and friends, set where it is registered); the ones the plugin used last time are
 * remembered in weapon-defaults.yml. When an update changes one of them, the server's value follows it only if it
 * still equals the old default, so a value the server owner chose is never overwritten. Run once at startup, after
 * the weapons are registered. The first start after this was added has nothing to compare with, so it only records
 * the defaults.
 */
public final class WeaponDefaultsSync {

    private static final String[] FIELDS = {"tier", "price", "points"};

    private WeaponDefaultsSync() {
    }

    public static void run(JavaPlugin plugin, WeaponManager weapons) {
        File file = new File(plugin.getDataFolder(), "weapon-defaults.yml");
        YamlConfiguration recorded = YamlConfiguration.loadConfiguration(file);
        FileConfiguration config = plugin.getConfig();

        boolean configChanged = false;
        for (CustomWeapon weapon : weapons.all()) {
            for (String field : FIELDS) {
                String path = "weapons." + weapon.id() + "." + field;
                Integer current = defaultOf(weapon, field);
                if (current == null) continue;

                if (recorded.isSet(path)) {
                    int before = recorded.getInt(path);
                    if (before != current && config.isSet(path) && config.getInt(path) == before) {
                        config.set(path, current);
                        configChanged = true;
                        plugin.getLogger().info("Default " + field + " of " + weapon.id() + " changed from " + before
                                + " to " + current + ": weapons.yml follows it.");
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

    private static Integer defaultOf(CustomWeapon weapon, String field) {
        return switch (field) {
            case "tier" -> weapon.defaultTier();
            case "price" -> weapon.defaultPrice();
            default -> weapon.defaultPoints() >= 0 ? weapon.defaultPoints() : null;
        };
    }
}
