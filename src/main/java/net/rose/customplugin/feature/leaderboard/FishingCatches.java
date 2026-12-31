package net.rose.customplugin.feature.leaderboard;

import net.rose.customplugin.util.AsyncFiles;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Counts successful catches per player, saved in fishing-catches.yml. Vanilla's fish_caught statistic only counts
 * actual fish, so keys, kill tokens and other loot need their own counter.
 */
final class FishingCatches implements Listener {

    private final JavaPlugin plugin;
    private final File file;
    private final Map<UUID, Long> counts = new HashMap<>();

    FishingCatches(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "fishing-catches.yml");
    }

    void load() {
        counts.clear();
        if (!file.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        for (String key : yaml.getKeys(false)) {
            try {
                counts.put(UUID.fromString(key), yaml.getLong(key));
            } catch (IllegalArgumentException ignored) {
                // not a player id
            }
        }
    }

    Map<UUID, Long> all() {
        return counts;
    }

    // MONITOR: a catch cancelled by anything else (such as the fishing area) doesn't count
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCatch(PlayerFishEvent event) {
        // CAUGHT_FISH is only fired when something is actually reeled up, not on an empty cast
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        if (!(event.getCaught() instanceof Item)) return;
        counts.merge(event.getPlayer().getUniqueId(), 1L, Long::sum);
        save();
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        counts.forEach((id, count) -> yaml.set(id.toString(), count));
        AsyncFiles.write(plugin, file, yaml.saveToString());
    }
}
