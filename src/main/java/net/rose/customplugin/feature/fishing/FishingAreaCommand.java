package net.rose.customplugin.feature.fishing;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

/**
 * /fishingarea pos1 | pos2 | radius &lt;blocks&gt; | show | clear | info - sets the only area where fishing works.
 * pos1 and pos2 use the block you stand in; radius makes a square area around you, from the bottom to the top of the world.
 * show toggles particle walls that mark the area's edge (only you see them).
 */
public final class FishingAreaCommand implements CommandExecutor, TabCompleter {

    private static final List<String> ACTIONS = List.of("pos1", "pos2", "radius", "show", "clear", "info");

    private final FishingArea area;
    private final FishingAreaVisualizer visualizer;

    public FishingAreaCommand(FishingArea area, FishingAreaVisualizer visualizer) {
        this.area = area;
        this.visualizer = visualizer;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String action = args.length >= 1 ? args[0].toLowerCase(Locale.ROOT) : "info";

        if (action.equals("info")) {
            send(sender, area.describe(), NamedTextColor.YELLOW);
            return true;
        }
        if (action.equals("clear")) {
            area.clear();
            send(sender, "Fishing area removed. Fishing works everywhere again.", NamedTextColor.GREEN);
            return true;
        }
        if (!(sender instanceof Player player)) {
            send(sender, "Run this in game.", NamedTextColor.RED);
            return true;
        }

        switch (action) {
            case "pos1" -> {
                area.setCorner(0, player.getLocation());
                send(sender, "Corner 1 set. " + area.describe(), NamedTextColor.GREEN);
            }
            case "pos2" -> {
                area.setCorner(1, player.getLocation());
                send(sender, "Corner 2 set. " + area.describe(), NamedTextColor.GREEN);
            }
            case "show" -> {
                if (!area.isDefined()) {
                    send(sender, "No fishing area is set yet. " + area.describe(), NamedTextColor.RED);
                } else if (!player.getWorld().getName().equals(area.worldName())) {
                    send(sender, "The fishing area is in " + area.worldName() + ", not this world.", NamedTextColor.RED);
                } else if (visualizer.toggle(player)) {
                    send(sender, "Showing the fishing area edge with particles (turns off after a minute, or run it again).", NamedTextColor.GREEN);
                } else {
                    send(sender, "Stopped showing the fishing area.", NamedTextColor.YELLOW);
                }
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
                area.setRadius(player.getLocation(), radius);
                send(sender, "Fishing area set around you. " + area.describe(), NamedTextColor.GREEN);
            }
            default -> send(sender, "Usage: /" + label + " <pos1|pos2|radius <blocks>|show|clear|info>", NamedTextColor.YELLOW);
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
