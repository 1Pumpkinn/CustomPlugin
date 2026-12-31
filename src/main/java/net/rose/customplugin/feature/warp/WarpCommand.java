package net.rose.customplugin.feature.warp;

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
 * /warp &lt;name&gt; warps you to a saved warp after the countdown. Players can't type it: an NPC runs it for them, or the
 * console runs /warp &lt;name&gt; &lt;player&gt;. /warp list shows the warps to admins. Admins
 * (customplugin.warp.admin) set up warps with /warp set &lt;name&gt; (at their position) and remove them with
 * /warp delete &lt;name&gt;.
 */
public final class WarpCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN = "customplugin.warp.admin";

    private final WarpManager warps;

    public WarpCommand(WarpManager warps) {
        this.warps = warps;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(Component.text("Usage: /" + label + " <name> | list"
                    + (sender.hasPermission(ADMIN) ? " | set <name> | delete <name>" : ""), NamedTextColor.RED));
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "list" -> list(sender);
            case "set" -> set(sender, label, args);
            case "delete", "remove", "del" -> delete(sender, label, args);
            default -> {
                Player target = sender instanceof Player player ? player
                        : args.length > 1 ? sender.getServer().getPlayerExact(args[1]) : null;
                if (target == null) {
                    sender.sendMessage(Component.text("Usage: /" + label + " <name> <online player>", NamedTextColor.RED));
                    return true;
                }
                warps.start(target, args[0]);
            }
        }
        return true;
    }

    private void list(CommandSender sender) {
        List<String> names = warps.names();
        if (names.isEmpty()) {
            sender.sendMessage(Component.text("There are no warps yet.", NamedTextColor.YELLOW));
            return;
        }
        sender.sendMessage(Component.text("Warps (" + names.size() + "): ", NamedTextColor.GOLD)
                .append(Component.text(String.join(", ", names), NamedTextColor.WHITE)));
    }

    private void set(CommandSender sender, String label, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            sender.sendMessage(Component.text("You don't have permission to set warps.", NamedTextColor.RED));
            return;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only a player can set a warp (it uses your position).", NamedTextColor.RED));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(Component.text("Usage: /" + label + " set <name>", NamedTextColor.RED));
            return;
        }
        if (!WarpManager.validName(args[1])) {
            sender.sendMessage(Component.text("A warp name can use letters, numbers, - and _ (up to 32 characters).",
                    NamedTextColor.RED));
            return;
        }
        boolean existed = warps.set(args[1], player.getLocation());
        sender.sendMessage(Component.text((existed ? "Moved warp " : "Set warp ") + args[1] + " to where you stand.",
                NamedTextColor.GREEN));
    }

    private void delete(CommandSender sender, String label, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            sender.sendMessage(Component.text("You don't have permission to delete warps.", NamedTextColor.RED));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(Component.text("Usage: /" + label + " delete <name>", NamedTextColor.RED));
            return;
        }
        if (warps.delete(args[1])) {
            sender.sendMessage(Component.text("Deleted warp " + args[1] + ".", NamedTextColor.GREEN));
        } else {
            sender.sendMessage(Component.text("There is no warp called '" + args[1] + "'.", NamedTextColor.RED));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        boolean admin = sender.hasPermission(ADMIN);

        if (args.length == 1) {
            List<String> options = new ArrayList<>(warps.names());
            options.add("list");
            if (admin) {
                options.add("set");
                options.add("delete");
            }
            return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
        }
        if (args.length == 2 && admin && args[0].equalsIgnoreCase("delete")) {
            return warps.names().stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
        }
        return List.of();
    }
}
