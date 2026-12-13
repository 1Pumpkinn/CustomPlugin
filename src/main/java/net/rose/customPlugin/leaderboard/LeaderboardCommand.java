package net.rose.customPlugin.leaderboard;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /leaderboard spawn [top|bottom] | remove | turn | refresh | list: admin tools for the leaderboard holograms.
 * Needs customplugin.leaderboard.admin.
 */
public final class LeaderboardCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN = "customplugin.leaderboard.admin";

    private final LeaderboardManager leaderboard;

    public LeaderboardCommand(LeaderboardManager leaderboard) {
        this.leaderboard = leaderboard;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            send(sender, "You can't do that.", NamedTextColor.RED);
            return true;
        }
        if (args.length == 0) {
            send(sender, "Usage: /" + label + " <spawn [top|bottom]|remove|turn|refresh|list>", NamedTextColor.YELLOW);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "spawn" -> {
                if (!(sender instanceof Player player)) {
                    send(sender, "Only a player can place a leaderboard.", NamedTextColor.RED);
                    return true;
                }
                boolean top = args.length < 2 ? leaderboard.defaultTabsOnTop() : !args[1].equalsIgnoreCase("bottom");
                leaderboard.place(player, top);
                send(sender, "Placed a leaderboard in front of you, facing you. If it reads backwards use /" + label + " turn.",
                        NamedTextColor.GREEN);
            }
            case "remove", "turn" -> {
                if (!(sender instanceof Player player)) {
                    send(sender, "Only a player can do that, stand next to the leaderboard.", NamedTextColor.RED);
                    return true;
                }
                boolean remove = args[0].equalsIgnoreCase("remove");
                boolean done = remove ? leaderboard.removeNearest(player.getLocation()) : leaderboard.turnNearest(player.getLocation());
                if (!done) send(sender, "No leaderboard within 12 blocks.", NamedTextColor.RED);
                else send(sender, remove ? "Removed the leaderboard." : "Turned the leaderboard round.", NamedTextColor.GREEN);
            }
            case "refresh" -> {
                leaderboard.respawnAll();
                send(sender, "Rebuilt the leaderboards and refreshing the numbers.", NamedTextColor.GREEN);
            }
            case "list" -> {
                if (leaderboard.count() == 0) {
                    send(sender, "No leaderboards placed. Use /" + label + " spawn.", NamedTextColor.YELLOW);
                } else {
                    for (String line : leaderboard.describe()) send(sender, line, NamedTextColor.YELLOW);
                }
            }
            default -> send(sender, "Usage: /" + label + " <spawn [top|bottom]|remove|turn|refresh|list>", NamedTextColor.YELLOW);
        }
        return true;
    }

    private static void send(CommandSender sender, String message, NamedTextColor color) {
        sender.sendMessage(Component.text(message, color));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (!sender.hasPermission(ADMIN)) return options;
        if (args.length == 1) options.addAll(List.of("spawn", "remove", "turn", "refresh", "list"));
        else if (args.length == 2 && args[0].equalsIgnoreCase("spawn")) options.addAll(List.of("top", "bottom"));
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(option -> !option.startsWith(typed));
        return options;
    }
}
