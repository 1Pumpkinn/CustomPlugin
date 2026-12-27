package net.rose.customplugin.feature.events.advent;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /adventnpc spawn | remove | reset &lt;player&gt; [day]: admin tools for the advent calendar. Players can't open the
 * calendar from chat, so this is where the NPC is placed and where a player's doors are closed again (for testing).
 * Needs customplugin.advent.admin.
 */
public final class AdventNpcCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN = "customplugin.advent.admin";

    private final AdventNpc npc;
    private final AdventCalendar calendar;

    public AdventNpcCommand(AdventNpc npc, AdventCalendar calendar) {
        this.npc = npc;
        this.calendar = calendar;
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

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "spawn" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Component.text("Only a player can place the NPC.", NamedTextColor.RED));
                    return true;
                }
                Location feet = player.getLocation();
                // Face the player who placed it.
                npc.spawn(feet, feet.getYaw() + 180f);
                sender.sendMessage(Component.text("Placed the advent calendar NPC.", NamedTextColor.GREEN));
            }
            case "remove" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Component.text("Only a player can remove the NPC.", NamedTextColor.RED));
                    return true;
                }
                int removed = npc.removeNear(player.getLocation());
                sender.sendMessage(removed == 0
                        ? Component.text("No advent calendar NPC within 6 blocks.", NamedTextColor.RED)
                        : Component.text("Removed the advent calendar NPC.", NamedTextColor.GREEN));
            }
            case "reset" -> reset(sender, label, args);
            default -> usage(sender, label);
        }
        return true;
    }

    private void usage(CommandSender sender, String label) {
        sender.sendMessage(Component.text("Usage: /" + label + " <spawn|remove|reset <player> [day]>", NamedTextColor.YELLOW));
    }

    private void reset(CommandSender sender, String label, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(Component.text("Usage: /" + label + " reset <player> [day]", NamedTextColor.YELLOW));
            return;
        }
        Player target = sender.getServer().getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(Component.text("That player is not online.", NamedTextColor.RED));
            return;
        }
        if (args.length == 2) {
            calendar.resetAll(target);
            sender.sendMessage(Component.text("Closed every door for " + target.getName() + ".", NamedTextColor.GREEN));
            return;
        }
        int day;
        try {
            day = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            day = 0;
        }
        if (day < 1 || day > AdventCalendar.DAYS) {
            sender.sendMessage(Component.text("The day must be 1 to " + AdventCalendar.DAYS + ".", NamedTextColor.RED));
            return;
        }
        calendar.reset(target, day);
        sender.sendMessage(Component.text("Closed door " + day + " for " + target.getName() + ".", NamedTextColor.GREEN));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (!sender.hasPermission(ADMIN)) return options;

        if (args.length == 1) {
            options.addAll(List.of("spawn", "remove", "reset"));
        } else if (args.length == 2 && args[0].equalsIgnoreCase("reset")) {
            sender.getServer().getOnlinePlayers().forEach(player -> options.add(player.getName()));
        } else if (args.length == 3 && args[0].equalsIgnoreCase("reset")) {
            for (int day = 1; day <= AdventCalendar.DAYS; day++) options.add(String.valueOf(day));
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(typed));
        return options;
    }
}
