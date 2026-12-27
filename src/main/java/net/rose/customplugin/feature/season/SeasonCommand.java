package net.rose.customplugin.feature.season;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * /season status | snapshot | end | unlock | list [player] | add &lt;player&gt; &lt;weapon&gt; | remove &lt;player&gt; &lt;weapon&gt; | start &lt;number&gt;
 */
public final class SeasonCommand implements CommandExecutor, TabCompleter {

    private static final List<String> ACTIONS = List.of("status", "snapshot", "end", "unlock", "list", "add", "remove", "start");

    private final SeasonCarryover carryover;

    public SeasonCommand(SeasonCarryover carryover) {
        this.carryover = carryover;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            usage(sender, label);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "status" -> status(sender);
            case "snapshot" -> snapshot(sender, false);
            case "end" -> snapshot(sender, true);
            case "unlock" -> unlock(sender);
            case "list" -> list(sender, args);
            case "add" -> change(sender, args, true);
            case "remove" -> change(sender, args, false);
            case "start" -> start(sender, args);
            default -> usage(sender, label);
        }
        return true;
    }

    private void status(CommandSender sender) {
        send(sender, "Season " + carryover.season() + (carryover.isLocked() ? " (the list is locked for the reset)" : "") + ". "
                + carryover.recordedPlayers() + " player(s) on the carryover list, " + carryover.pendingPlayers()
                + " still waiting to get their weapons back.", NamedTextColor.GOLD);
        send(sender, "Carried weapons: " + String.join(", ", carryover.carriedIds()), NamedTextColor.GRAY);
    }

    private void snapshot(CommandSender sender, boolean end) {
        send(sender, end ? "Locking the list and reading every player's inventory and ender chest, online and offline..."
                : "Reading every player's inventory and ender chest, online and offline...", NamedTextColor.YELLOW);
        Consumer<SeasonCarryover.Snapshot> done = result -> {
            send(sender, "Done. " + result.online() + " online player(s) and " + result.files() + " saved player file(s) read, "
                    + result.changes() + " change(s) to the list."
                    + (result.unreadable() > 0 ? " " + result.unreadable() + " file(s) could not be read, see the console." : ""),
                    result.unreadable() > 0 ? NamedTextColor.YELLOW : NamedTextColor.GREEN);
            if (end) {
                send(sender, "The list is locked. Stop the server, wipe the worlds and the player data, start it again and run "
                        + "/season start <number>.", NamedTextColor.GREEN);
            }
        };
        if (end) {
            carryover.end(done);
        } else {
            carryover.snapshotAll(done);
        }
    }

    private void unlock(CommandSender sender) {
        carryover.unlock();
        send(sender, "The list is unlocked and follows what players carry again.", NamedTextColor.GREEN);
    }

    private void list(CommandSender sender, String[] args) {
        if (args.length >= 2) {
            UUID uuid = resolve(args[1]);
            if (uuid == null) {
                send(sender, "Player not found: " + args[1], NamedTextColor.RED);
                return;
            }
            Map<String, Integer> owned = carryover.weaponsOf(uuid);
            List<String> parts = new ArrayList<>();
            for (Map.Entry<String, Integer> entry : owned.entrySet()) parts.add(entry.getKey() + " x" + entry.getValue());
            send(sender, args[1] + ": " + (parts.isEmpty() ? "nothing on the list" : String.join(", ", parts)), NamedTextColor.YELLOW);
            return;
        }
        for (String id : carryover.carriedIds()) {
            int owners = 0;
            int copies = 0;
            for (UUID uuid : carryover.recordedUuids()) {
                int count = carryover.weaponsOf(uuid).getOrDefault(id, 0);
                if (count > 0) {
                    owners++;
                    copies += count;
                }
            }
            send(sender, id + ": " + copies + " copies with " + owners + " player(s)", NamedTextColor.YELLOW);
        }
    }

    private void change(CommandSender sender, String[] args, boolean add) {
        if (args.length < 3) {
            send(sender, "Usage: /season " + (add ? "add <player> <weapon> [amount]" : "remove <player> <weapon> [amount]"),
                    NamedTextColor.RED);
            return;
        }
        UUID uuid = resolve(args[1]);
        if (uuid == null) {
            send(sender, "Player not found: " + args[1], NamedTextColor.RED);
            return;
        }
        String id = args[2].toLowerCase(Locale.ROOT);
        int amount = add ? 1 : 0;
        if (args.length >= 4) {
            try {
                amount = Integer.parseInt(args[3]);
            } catch (NumberFormatException e) {
                send(sender, "That is not a number: " + args[3], NamedTextColor.RED);
                return;
            }
            if (add && amount < 1) {
                send(sender, "The amount has to be at least 1.", NamedTextColor.RED);
                return;
            }
        }
        if (add) {
            if (!carryover.isCarried(id)) {
                send(sender, id + " is not a limited weapon. Carried weapons: " + String.join(", ", carryover.carriedIds()),
                        NamedTextColor.RED);
                return;
            }
            int total = carryover.addManual(uuid, args[1], id, amount);
            send(sender, args[1] + " will keep " + amount + " more " + id + " (" + total + " added by hand in total).", NamedTextColor.GREEN);
        } else {
            int removed = carryover.remove(uuid, id, amount);
            send(sender, removed > 0 ? removed + " " + id + " taken off " + args[1] + "'s list."
                    : args[1] + " did not have " + id + " on the list.", removed > 0 ? NamedTextColor.GREEN : NamedTextColor.YELLOW);
        }
    }

    private void start(CommandSender sender, String[] args) {
        if (args.length < 2) {
            send(sender, "Usage: /season start <number> (the number of the new season, above " + carryover.season() + ")",
                    NamedTextColor.RED);
            return;
        }
        int number;
        try {
            number = Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            send(sender, "That is not a number: " + args[1], NamedTextColor.RED);
            return;
        }
        String problem = carryover.start(number);
        if (problem != null) {
            send(sender, problem, NamedTextColor.RED);
            return;
        }
        send(sender, "Season " + number + " started. Online players get their limited weapons back in a moment, everyone else "
                + "when they join. The old list was backed up as season-carryover-season" + (number - 1) + "-backup.yml.",
                NamedTextColor.GREEN);
    }

    private static UUID resolve(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online.getUniqueId();
        OfflinePlayer offline = Bukkit.getOfflinePlayerIfCached(name);
        return offline == null || !offline.hasPlayedBefore() ? null : offline.getUniqueId();
    }

    private static void usage(CommandSender sender, String label) {
        send(sender, "Usage: /" + label + " <status|snapshot|end|unlock|list [player]|add <player> <weapon> [amount]|remove <player> <weapon> [amount]|start <number>>",
                NamedTextColor.YELLOW);
    }

    private static void send(CommandSender sender, String text, NamedTextColor color) {
        sender.sendMessage(Component.text(text, color));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.addAll(ACTIONS);
        } else if (args.length == 2 && List.of("list", "add", "remove").contains(args[0].toLowerCase(Locale.ROOT))) {
            for (Player online : Bukkit.getOnlinePlayers()) options.add(online.getName());
        } else if (args.length == 3 && List.of("add", "remove").contains(args[0].toLowerCase(Locale.ROOT))) {
            options.addAll(carryover.carriedIds());
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(typed));
        return options;
    }
}
