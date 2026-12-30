package net.rose.customplugin.util;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Once per server: tier 1 used to be the best weapons and is now the cheapest (1 weapon point), with tier 3 the best
 * (3 points). Swaps every tier number 1 and 3 in a server's existing config, so the same weapons and rewards are meant.
 */
public final class TierOrderMigration {

    private static final String DONE = "weapon-limit.tier-order-version";

    private TierOrderMigration() {
    }

    public static void run(FileConfiguration config) {
        if (config.contains(DONE, true)) return;
        config.set(DONE, 2);

        // Only a config still in the old order is changed; a new server already has the new one.
        int old = 0;
        for (String id : new String[]{"gravestonemace", "metalicmace", "soultotem"}) {
            String path = "weapons." + id + ".tier";
            if (config.contains(path, true) && config.getInt(path) == 1) old++;
        }
        if (old < 2) return;

        for (String id : keys(config, "weapons")) flip(config, "weapons." + id + ".tier");
        flip(config, "weapon-limit.default-tier");
        swap(config, "shop.tier-prices.1", "shop.tier-prices.3");

        for (String id : keys(config, "contracts.list")) {
            String path = "contracts.list." + id + ".reward";
            if (!config.contains(path, true)) continue;
            String reward = String.valueOf(config.get(path)).trim();
            if (reward.equals("tier:1")) config.set(path, "tier:3");
            else if (reward.equals("tier:3")) config.set(path, "tier:1");
        }
        swap(config, "contracts.list.buy_tier_1.reward", "contracts.list.buy_tier_3.reward");
        swap(config, "contracts.list.buy_tier_1.target", "contracts.list.buy_tier_3.target");

        for (String crate : keys(config, "events.supply-drop.tiers")) {
            String path = "events.supply-drop.tiers." + crate + ".loot";
            if (!config.contains(path, true)) continue;
            List<Map<Object, Object>> loot = new ArrayList<>();
            for (Map<?, ?> entry : config.getMapList(path)) {
                Map<Object, Object> copy = new LinkedHashMap<>(entry);
                if ("tier-weapon".equalsIgnoreCase(String.valueOf(copy.get("type")))
                        && copy.get("tier") instanceof Number tier) {
                    copy.put("tier", flipped(tier.intValue()));
                }
                loot.add(copy);
            }
            config.set(path, loot);
        }
        flip(config, "events.capture-point.reward.tier-weapon");

        for (String level : keys(config, "prestige.levels")) {
            String discounts = "prestige.levels." + level + ".rewards.discounts.";
            swap(config, discounts + "1", discounts + "3");
        }
    }

    private static List<String> keys(FileConfiguration config, String path) {
        ConfigurationSection section = config.getConfigurationSection(path);
        return section == null ? List.of() : new ArrayList<>(section.getKeys(false));
    }

    private static int flipped(int tier) {
        return tier == 1 ? 3 : tier == 3 ? 1 : tier;
    }

    private static void flip(FileConfiguration config, String path) {
        if (config.contains(path, true)) config.set(path, flipped(config.getInt(path)));
    }

    /** Exchanges two settings; one that is missing is removed from the other side. */
    private static void swap(FileConfiguration config, String first, String second) {
        Object a = config.contains(first, true) ? config.get(first) : null;
        Object b = config.contains(second, true) ? config.get(second) : null;
        if (a == null && b == null) return;
        config.set(first, b);
        config.set(second, a);
    }
}
