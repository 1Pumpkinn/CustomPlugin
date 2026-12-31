package net.rose.customplugin.feature.crate;

import net.rose.customplugin.util.AsyncFiles;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.TabExecutor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.Map;

/**
 * /vip, /legend and /mythic: crate keys once per cooldown (24 hours unless changed). Claim times are kept in rank-claims.yml.
 * Admins change how long the cooldown is with /vip settime &lt;time&gt;.
 */
public final class RankKeyCommand implements TabExecutor {

    private static final long DAY_MS = 24L * 60 * 60 * 1000;
    private static final String ADMIN = "customplugin.rank.admin";
    /** 1d, 2h, 30m, 45s, or several together such as 1d12h. */
    private static final Pattern TIME_PART = Pattern.compile("(\\d{1,6})([dhms])");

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
        if (args.length > 0 && args[0].equalsIgnoreCase("settime") && sender.hasPermission(ADMIN)) {
            setTime(sender, command.getName().toLowerCase(), args);
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only players can claim rank keys.", NamedTextColor.RED));
            return true;
        }
        String rank = command.getName().toLowerCase();
        String path = player.getUniqueId() + "." + rank;
        long left = claimed.getLong(path) + cooldown(rank) - System.currentTimeMillis();
        if (left > 0) {
            player.sendMessage(Component.text("You can claim again in " + format(left) + ".",
                    NamedTextColor.RED));
            return true;
        }

        // Every crate has to exist first, so a missing one does not use up the claim.
        // A server with an older config has no rank-keys yet, so fall back to the jar's defaults.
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
                crates.claims().deliver(player, crates.createKey(crate, amount), rank + " keys"));
        player.sendMessage(Component.text("You claimed your keys! Next claim in " + format(cooldown(rank)) + ".", NamedTextColor.GREEN));
        return true;
    }

    private long cooldown(String rank) {
        return claimed.getLong("cooldowns." + rank, DAY_MS);
    }

    private void setTime(CommandSender sender, String rank, String[] args) {
        long time = args.length == 2 ? parse(args[1]) : -1;
        if (time < 0) {
            sender.sendMessage(Component.text("Usage: /" + rank + " settime <time, like 62h or 1d12h>",
                    NamedTextColor.RED));
            return;
        }
        claimed.set("cooldowns." + rank, time);
        AsyncFiles.write(plugin, file, claimed.saveToString());
        sender.sendMessage(Component.text("/" + rank + " now has a " + format(time) + " cooldown.",
                NamedTextColor.GREEN));
    }

    /** Milliseconds, or -1 if the text is not a time. */
    private static long parse(String text) {
        Matcher part = TIME_PART.matcher(text.toLowerCase());
        long total = 0;
        int end = 0;
        while (part.find() && part.start() == end) {
            long unit = switch (part.group(2)) {
                case "d" -> DAY_MS;
                case "h" -> 3_600_000L;
                case "m" -> 60_000L;
                default -> 1_000L;
            };
            total += Long.parseLong(part.group(1)) * unit;
            end = part.end();
        }
        return end > 0 && end == text.length() ? total : -1;
    }

    private static String format(long millis) {
        long minutes = (millis + 59_999) / 60_000;
        return (minutes / 60) + "h " + (minutes % 60) + "m";
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(ADMIN)) return List.of();
        if (args.length == 1) return List.of("settime");
        if (args.length == 2 && args[0].equalsIgnoreCase("settime")) return List.of("12h", "1d", "62h", "7d");
        return List.of();
    }
}
