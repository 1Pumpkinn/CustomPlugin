package net.rose.customPlugin.crate;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * How many times each player has opened each crate (crate-data.yml). It drives the guaranteed rewards. Changes are
 * written to disk shortly after (or at shutdown), not on every opening.
 */
public final class CratePlayerData {

    private final JavaPlugin plugin;
    private final File file;
    private final Map<UUID, Map<String, Integer>> opens = new HashMap<>();
    private boolean dirty;

    public CratePlayerData(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "crate-data.yml");
        load();
    }

    private void load() {
        opens.clear();
        if (!file.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection players = yaml.getConfigurationSection("opens");
        if (players == null) return;
        for (String key : players.getKeys(false)) {
            UUID id;
            try {
                id = UUID.fromString(key);
            } catch (IllegalArgumentException e) {
                continue;
            }
            ConfigurationSection crates = players.getConfigurationSection(key);
            if (crates == null) continue;
            Map<String, Integer> counts = new HashMap<>();
            for (String crate : crates.getKeys(false)) counts.put(crate, crates.getInt(crate));
            opens.put(id, counts);
        }
    }

    /** How many times the player has opened the crate. */
    public int get(UUID player, String crateId) {
        Map<String, Integer> counts = opens.get(player);
        return counts == null ? 0 : counts.getOrDefault(crateId, 0);
    }

    /** Counts one more opening and returns the new total. */
    public int increment(UUID player, String crateId) {
        int next = opens.computeIfAbsent(player, id -> new HashMap<>()).merge(crateId, 1, Integer::sum);
        dirty = true;
        return next;
    }

    public void reset(UUID player, String crateId) {
        Map<String, Integer> counts = opens.get(player);
        if (counts != null && counts.remove(crateId) != null) dirty = true;
    }

    /** Forgets a deleted crate for everyone. */
    public void forget(String crateId) {
        for (Map<String, Integer> counts : opens.values()) {
            if (counts.remove(crateId) != null) dirty = true;
        }
    }

    /** Writes to disk if anything changed since the last write. */
    public void flush() {
        if (!dirty) return;
        dirty = false;
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, Map<String, Integer>> player : opens.entrySet()) {
            for (Map.Entry<String, Integer> crate : player.getValue().entrySet()) {
                yaml.set("opens." + player.getKey() + "." + crate.getKey(), crate.getValue());
            }
        }
        try {
            plugin.getDataFolder().mkdirs();
            yaml.save(file);
        } catch (IOException e) {
            dirty = true;
            plugin.getLogger().warning("Could not save crate-data.yml: " + e.getMessage());
        }
    }
}
