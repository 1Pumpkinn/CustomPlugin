package net.rose.customplugin.api.registry;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/** Tier, points and price, read live from weapons.yml. */
public final class WeaponSettings {

    private static final int DEFAULT_PRICE = 5;

    private final JavaPlugin plugin;

    public WeaponSettings(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Configured tier or the default. */
    public int tier(String id) {
        FileConfiguration config = plugin.getConfig();
        int fallback = Math.max(1, config.getInt("weapon-limit.default-tier", 1));
        return Math.max(1, config.getInt("weapons." + id + ".tier", fallback));
    }

    /** Points for a tier. */
    public int pointsForTier(int tier) {
        return Math.max(0, plugin.getConfig().getInt("weapon-limit.tier-points." + tier, 1));
    }

    /** Own points, else tier points. */
    public int points(String id) {
        FileConfiguration config = plugin.getConfig();
        if (config.isSet("weapons." + id + ".points")) {
            return Math.max(0, config.getInt("weapons." + id + ".points"));
        }
        return pointsForTier(tier(id));
    }

    /** Own price, else tier price, else default. */
    public int price(String id) {
        FileConfiguration config = plugin.getConfig();
        int tierPrice = config.getInt("shop.tier-prices." + tier(id), config.getInt("shop.default-price", DEFAULT_PRICE));
        return Math.max(1, config.getInt("weapons." + id + ".price", tierPrice));
    }
}
