package net.rose.customplugin.feature.crate;

import net.rose.customplugin.util.AsyncFiles;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/** /vip, /legend and /mythic: crate keys once every 24 hours. Claim times are kept in rank-claims.yml. */
public final class RankKeyCommand implements CommandExecutor {

    private static final long DAY_MS = 24L * 60 * 60 * 1000;

    private final JavaPlugin plugin;
    private final CrateManager crates;
    private final File file;
    private final YamlConfiguration claimed;

    public RankKeyCommand(JavaPlugin plugin, CrateManager crates) {
        this.plugin = plugin;
        this.crates = crates;
        this.file = new File(plugin.getDataFolder(), "rank-claims.yml");
        this.claimed = YamlConfiguration.loadConfiguration(file);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only players can claim rank keys.", NamedTextColor.RED));
            return true;
        }
        String rank = command.getName().toLowerCase();
        String path = player.getUniqueId() + "." + rank;
        long left = claimed.getLong(path) + DAY_MS - System.currentTimeMillis();
        if (left > 0) {
            long minutes = (left + 59_999) / 60_000;
            player.sendMessage(Component.text("You can claim again in " + (minutes / 60) + "h " + (minutes % 60) + "m.",
                    NamedTextColor.RED));
            return true;
        }

        // Every crate has to exist first, so a missing one does not use up the day's claim.
        // A server with an older config.yml has no rank-keys yet, so fall back to the jar's defaults.
        Configuration config = plugin.getConfig();
        String setting = "rank-keys." + rank;
        if (!config.isSet(setting) && config.getDefaults() != null) config = config.getDefaults();
        ConfigurationSection section = config.getConfigurationSection(setting);
        Map<Crate, Integer> keys = new LinkedHashMap<>();
        if (section != null) {
            for (String id : section.getKeys(false)) {
                Crate crate = crates.get(id);
                if (crate == null) {
                    plugin.getLogger().warning("rank-keys." + rank + ": there is no crate called " + id);
                    keys.clear();
                    break;
                }
                int amount = section.getInt(id);
                if (amount > 0) keys.put(crate, amount);
            }
        }
        if (keys.isEmpty()) {
            player.sendMessage(Component.text("These keys are not set up yet, tell an admin.", NamedTextColor.RED));
            return true;
        }

        claimed.set(path, System.currentTimeMillis());
        AsyncFiles.write(plugin, file, claimed.saveToString());
        keys.forEach((crate, amount) ->
                crates.claims().deliver(player, crates.createKey(crate, amount), rank + " daily keys"));
        player.sendMessage(Component.text("You claimed your daily keys!", NamedTextColor.GREEN));
        return true;
    }
}
