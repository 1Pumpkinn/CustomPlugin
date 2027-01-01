package net.rose.customplugin.feature.nocollision;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;

import java.util.List;

/** /nocollision add|remove &lt;region&gt; and /nocollision list. */
public final class NoCollisionCommand implements TabExecutor {

    private final NoCollision noCollision;

    public NoCollisionCommand(NoCollision noCollision) {
        this.noCollision = noCollision;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("list")) {
            List<String> regions = noCollision.regions();
            reply(sender, regions.isEmpty() ? "No regions have collision turned off."
                    : "No collision in: " + String.join(", ", regions), NamedTextColor.YELLOW);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("add")) {
            if (noCollision.worldGuardMissing()) {
                reply(sender, "WorldGuard is not installed.", NamedTextColor.RED);
            } else if (!noCollision.regionExists(args[1])) {
                reply(sender, "WorldGuard has no region named " + args[1] + ".", NamedTextColor.RED);
            } else if (noCollision.add(args[1])) {
                reply(sender, "Collision is now off in " + args[1] + ".", NamedTextColor.GREEN);
            } else {
                reply(sender, "Collision is already off in " + args[1] + ".", NamedTextColor.RED);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("remove")) {
            if (noCollision.remove(args[1])) {
                reply(sender, "Collision is back on in " + args[1] + ".", NamedTextColor.GREEN);
            } else {
                reply(sender, args[1] + " is not on the list.", NamedTextColor.RED);
            }
        } else {
            reply(sender, "Usage: /" + label + " <add|remove> <region> or /" + label + " list", NamedTextColor.RED);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return List.of("add", "remove", "list").stream()
                    .filter(option -> option.startsWith(args[0].toLowerCase())).toList();
        }
        return args.length == 2 && args[0].equalsIgnoreCase("remove") ? noCollision.regions() : List.of();
    }

    private static void reply(CommandSender sender, String message, NamedTextColor color) {
        sender.sendMessage(Component.text(message, color));
    }
}
