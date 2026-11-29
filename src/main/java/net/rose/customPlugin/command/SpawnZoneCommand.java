package net.rose.customPlugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.util.SpawnZone;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

/**
 * /spawnzone pos1 | pos2 | radius &lt;blocks&gt; | clear | info - sets the spawn region players in combat can't enter.
 * pos1 and pos2 use the block you stand in; radius makes a square zone around you, from the bottom to the top of the world.
 */
public final class SpawnZoneCommand implements CommandExecutor, TabCompleter {

    private static final List<String> ACTIONS = List.of("pos1", "pos2", "radius", "clear", "info");

    private final SpawnZone zone;

    public SpawnZoneCommand(SpawnZone zone) {
        this.zone = zone;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String action = args.length >= 1 ? args[0].toLowerCase(Locale.ROOT) : "info";

        if (action.equals("info")) {
            send(sender, zone.describe(), NamedTextColor.YELLOW);
            return true;
        }
        if (action.equals("clear")) {
            zone.clear();
            send(sender, "Spawn zone removed.", NamedTextColor.GREEN);
            return true;
        }
        if (!(sender instanceof Player player)) {
            send(sender, "Run this in game.", NamedTextColor.RED);
            return true;
        }

        switch (action) {
            case "pos1" -> {
                zone.setCorner(0, player.getLocation());
                send(sender, "Corner 1 set. " + zone.describe(), NamedTextColor.GREEN);
            }
            case "pos2" -> {
                zone.setCorner(1, player.getLocation());
                send(sender, "Corner 2 set. " + zone.describe(), NamedTextColor.GREEN);
            }
            case "radius" -> {
                int radius;
                try {
                    radius = Integer.parseInt(args.length >= 2 ? args[1] : "");
                } catch (NumberFormatException e) {
                    radius = -1;
                }
                if (radius < 1 || radius > 10_000) {
                    send(sender, "Usage: /" + label + " radius <1-10000>", NamedTextColor.RED);
                    return true;
                }
                zone.setRadius(player.getLocation(), radius);
                send(sender, "Spawn zone set around you. " + zone.describe(), NamedTextColor.GREEN);
            }
            default -> send(sender, "Usage: /" + label + " <pos1|pos2|radius <blocks>|clear|info>", NamedTextColor.YELLOW);
        }
        return true;
    }

    private static void send(CommandSender sender, String text, NamedTextColor color) {
        sender.sendMessage(Component.text(text, color));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        String typed = args[0].toLowerCase(Locale.ROOT);
        return ACTIONS.stream().filter(a -> a.startsWith(typed)).toList();
    }
}
