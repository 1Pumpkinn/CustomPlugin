package net.rose.customplugin.feature.events;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.feature.events.supplydrop.SupplyDrop;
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
 * /event list | /event &lt;supplydrop|capture|killtokenrain&gt; start [tier] [here|x z] | stop | status. The tier (low, mid, high)
 * is only for the supply drop; without it the tier is random like the automatic ones. Starts and stops the server events
 * by hand (they also run on their own, see {@link EventManager}). Needs customplugin.events.admin.
 */
public final class EventCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN = "customplugin.events.admin";

    private final EventManager manager;
    private final EventLocations locations;

    public EventCommand(EventManager manager, EventLocations locations) {
        this.manager = manager;
        this.locations = locations;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            sender.sendMessage(Component.text("You can't do that.", NamedTextColor.RED));
            return true;
        }
        if (args.length == 0) {
            usage(sender, label);
            return true;
        }
        if (args[0].equalsIgnoreCase("list")) {
            manager.describe().forEach(sender::sendMessage);
            return true;
        }

        ServerEvent event = manager.byId(args[0]);
        if (event == null || args.length < 2) {
            usage(sender, label);
            return true;
        }

        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "status" -> sender.sendMessage(Component.text(event.displayName() + ": " + event.status(), NamedTextColor.YELLOW));
            case "stop" -> {
                event.stop();
                sender.sendMessage(Component.text("Stopped the " + event.displayName() + ".", NamedTextColor.GREEN));
            }
            case "start" -> start(sender, label, event, args);
            default -> usage(sender, label);
        }
        return true;
    }

    private void start(CommandSender sender, String label, ServerEvent event, String[] argv) {
        // A supply drop can be told its tier right after "start": /event supplydrop start high here
        String[] args = argv;
        String tier = null;
        if (event instanceof SupplyDrop && args.length >= 3) {
            for (String key : ((SupplyDrop) event).tierKeys()) {
                if (key.equalsIgnoreCase(args[2])) tier = key;
            }
            if (tier != null) {
                List<String> rest = new ArrayList<>(List.of(args));
                rest.remove(2);
                args = rest.toArray(new String[0]);
            }
        }
        final String chosen = tier;
        java.util.function.BiConsumer<Location, String> run = (at, ignored) -> {
            java.util.function.Consumer<String> reply = message -> sender.sendMessage(Component.text(message, NamedTextColor.GREEN));
            if (event instanceof SupplyDrop drop) drop.start(at, chosen, reply);
            else event.start(at, reply);
        };
        if (args.length == 2) {
            run.accept(null, null);
            return;
        }
        if (args.length == 3 && args[2].equalsIgnoreCase("here")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(Component.text("Only a player can use \"here\".", NamedTextColor.RED));
                return;
            }
            run.accept(player.getLocation(), null);
            return;
        }
        if (args.length == 4) {
            int x, z;
            try {
                x = Integer.parseInt(args[2]);
                z = Integer.parseInt(args[3]);
            } catch (NumberFormatException e) {
                sender.sendMessage(Component.text("x and z must be whole numbers.", NamedTextColor.RED));
                return;
            }
            World world = sender instanceof Player player ? player.getWorld() : locations.world();
            locations.resolve(world, x, z, spot -> {
                if (spot == null) {
                    sender.sendMessage(Component.text("That spot is water, lava or empty, pick another.", NamedTextColor.RED));
                    return;
                }
                run.accept(spot, null);
            });
            return;
        }
        sender.sendMessage(Component.text("Usage: /" + label + " " + event.id() + " start [tier] [here|<x> <z>]", NamedTextColor.YELLOW));
    }

    private void usage(CommandSender sender, String label) {
        sender.sendMessage(Component.text("Usage: /" + label + " list  |  /" + label
                + " <supplydrop|capture|killtokenrain> <start [low|mid|high] [here|x z]|stop|status>", NamedTextColor.YELLOW));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (!sender.hasPermission(ADMIN)) return options;

        if (args.length == 1) {
            options.add("list");
            manager.events().forEach(event -> options.add(event.id()));
        } else if (args.length == 2) {
            options.addAll(List.of("start", "stop", "status"));
        } else if (args.length == 3 && args[1].equalsIgnoreCase("start")) {
            options.add("here");
            ServerEvent event = manager.byId(args[0]);
            if (event instanceof SupplyDrop drop) options.addAll(drop.tierKeys());
        } else if (args.length == 4 && args[1].equalsIgnoreCase("start")) {
            options.add("here");
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(typed));
        return options;
    }
}
