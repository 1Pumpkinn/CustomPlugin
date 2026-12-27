package net.rose.customplugin.feature.leaderboard;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /leaderboard spawn | remove | turn | rotate | face | center | movehere | move | refresh | list: admin tools for the leaderboard menus.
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
            send(sender, "Usage: /" + label + " <spawn|remove|turn|rotate|face|center|movehere|move|refresh|list>", NamedTextColor.YELLOW);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "spawn" -> {
                if (!(sender instanceof Player player)) {
                    send(sender, "Only a player can place a leaderboard.", NamedTextColor.RED);
                    return true;
                }
                leaderboard.place(player);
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
            case "center" -> {
                Integer id = parseId(sender, args, 1, label);
                if (id != null && id == INVALID) return true;
                int moved = leaderboard.center(id, sender instanceof Player p ? p.getLocation() : null);
                if (moved < 0) noBoard(sender, id, label);
                else send(sender, "Centered leaderboard #" + moved + " on its block and straightened it.", NamedTextColor.GREEN);
            }
            case "rotate" -> {
                if (args.length < 4) {
                    send(sender, "Usage: /" + label + " rotate <yaw> <pitch> <roll> [id]  (degrees, ~ keeps, ~15 adds 15)",
                            NamedTextColor.YELLOW);
                    return true;
                }
                Integer id = parseId(sender, args, 4, label);
                if (id != null && id == INVALID) return true;
                Float[] angles = new Float[3];
                boolean[] relative = new boolean[3];
                try {
                    for (int i = 0; i < 3; i++) {
                        String text = args[i + 1];
                        relative[i] = text.startsWith("~");
                        if (text.equals("~")) continue;
                        float value = Float.parseFloat(relative[i] ? text.substring(1) : text);
                        if (!Float.isFinite(value)) throw new NumberFormatException(text);
                        angles[i] = value;
                    }
                } catch (NumberFormatException e) {
                    send(sender, "Angles must be numbers (or ~ for relative).", NamedTextColor.RED);
                    return true;
                }
                int turned = leaderboard.rotate(id, sender instanceof Player p ? p.getLocation() : null,
                        angles[0], angles[1], angles[2], relative[0], relative[1], relative[2]);
                if (turned < 0) noBoard(sender, id, label);
                else send(sender, "Rotated leaderboard #" + turned + ".", NamedTextColor.GREEN);
            }
            case "face" -> {
                if (!(sender instanceof Player player)) {
                    send(sender, "Only a player can use face, use /" + label + " rotate instead.", NamedTextColor.RED);
                    return true;
                }
                Integer id = parseId(sender, args, 1, label);
                if (id != null && id == INVALID) return true;
                int turned = leaderboard.face(id, player.getEyeLocation());
                if (turned < 0) noBoard(sender, id, label);
                else send(sender, "Leaderboard #" + turned + " now points at you.", NamedTextColor.GREEN);
            }
            case "movehere" -> {
                if (!(sender instanceof Player player)) {
                    send(sender, "Only a player can use movehere, use /" + label + " move <x> <y> <z> <id> instead.", NamedTextColor.RED);
                    return true;
                }
                Integer id = parseId(sender, args, 1, label);
                if (id != null && id == INVALID) return true;
                int moved = leaderboard.moveTo(id, player.getLocation(), player.getLocation());
                if (moved < 0) noBoard(sender, id, label);
                else send(sender, "Moved leaderboard #" + moved + " to where you stand. Use /" + label
                        + " center to snap it to the block, /" + label + " turn if it faces the wrong way.", NamedTextColor.GREEN);
            }
            case "move" -> {
                if (args.length < 4) {
                    send(sender, "Usage: /" + label + " move <x> <y> <z> [id]  (~ works for relative coordinates)", NamedTextColor.YELLOW);
                    return true;
                }
                Integer id = parseId(sender, args, 4, label);
                if (id != null && id == INVALID) return true;
                Player player = sender instanceof Player p ? p : null;
                World world = player != null ? player.getWorld() : leaderboard.worldOf(id);
                if (world == null) {
                    send(sender, "From the console give the board's id: /" + label + " move <x> <y> <z> <id>", NamedTextColor.RED);
                    return true;
                }
                Location from = player != null ? player.getLocation() : new Location(world, 0, 0, 0);
                double x, y, z;
                try {
                    x = coordinate(args[1], from.getX());
                    y = coordinate(args[2], from.getY());
                    z = coordinate(args[3], from.getZ());
                } catch (NumberFormatException e) {
                    send(sender, "Coordinates must be numbers (or ~ for relative).", NamedTextColor.RED);
                    return true;
                }
                int moved = leaderboard.moveTo(id, player != null ? player.getLocation() : null, new Location(world, x, y, z));
                if (moved < 0) noBoard(sender, id, label);
                else send(sender, "Moved leaderboard #" + moved + " to " + trim(x) + " " + trim(y) + " " + trim(z) + ".", NamedTextColor.GREEN);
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
            default -> send(sender, "Usage: /" + label + " <spawn|remove|turn|rotate|face|center|movehere|move|refresh|list>", NamedTextColor.YELLOW);
        }
        return true;
    }

    private static final int INVALID = Integer.MIN_VALUE;

    /** The optional board id at {@code args[index]}: null if absent, {@link #INVALID} (after telling the sender) if bad. */
    private static Integer parseId(CommandSender sender, String[] args, int index, String label) {
        if (args.length <= index) return null;
        try {
            return Integer.parseInt(args[index].replace("#", ""));
        } catch (NumberFormatException e) {
            send(sender, "'" + args[index] + "' is not a board id, see /" + label + " list.", NamedTextColor.RED);
            return INVALID;
        }
    }

    private void noBoard(CommandSender sender, Integer id, String label) {
        if (id != null) send(sender, "No leaderboard with id " + id + ", see /" + label + " list.", NamedTextColor.RED);
        else send(sender, "No leaderboard within 12 blocks. Stand next to it or give its id, see /" + label + " list.", NamedTextColor.RED);
    }

    /** A coordinate, where ~ means "where I am" and ~5 or ~-5 means "5 away from where I am". */
    private static double coordinate(String text, double current) {
        if (!text.startsWith("~")) return Double.parseDouble(text);
        return text.length() == 1 ? current : current + Double.parseDouble(text.substring(1));
    }

    private static String trim(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.2f", value);
    }

    private static void send(CommandSender sender, String message, NamedTextColor color) {
        sender.sendMessage(Component.text(message, color));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (!sender.hasPermission(ADMIN)) return options;
        if (args.length == 1) options.addAll(List.of("spawn", "remove", "turn", "rotate", "face", "center", "movehere", "move", "refresh", "list"));
        String sub = args.length > 1 ? args[0].toLowerCase(Locale.ROOT) : "";
        if (args.length == 2 && (sub.equals("center") || sub.equals("movehere") || sub.equals("face"))) options.addAll(leaderboard.ids());
        if (sub.equals("move") && args.length >= 2 && args.length <= 4) options.add("~");
        if (sub.equals("move") && args.length == 5) options.addAll(leaderboard.ids());
        if (sub.equals("rotate") && args.length >= 2 && args.length <= 4) options.addAll(List.of("~", "~15", "~-15", "0", "45", "90"));
        if (sub.equals("rotate") && args.length == 5) options.addAll(leaderboard.ids());
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(option -> !option.startsWith(typed));
        return options;
    }
}
