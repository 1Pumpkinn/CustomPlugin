package net.rose.customPlugin.advent;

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
 * /advent opens the calendar. /advent reset &lt;player&gt; [day] closes a player's doors again (all of them, or one
 * day), for testing; it needs customplugin.advent.admin.
 */
public final class AdventCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN = "customplugin.advent.admin";

    private final AdventMenu menu;
    private final AdventCalendar calendar;

    public AdventCommand(AdventMenu menu, AdventCalendar calendar) {
        this.menu = menu;
        this.calendar = calendar;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("reset")) {
            reset(sender, label, args);
            return true;
        }
        if (sender instanceof Player player) {
            menu.open(player);
        } else {
            sender.sendMessage(Component.text("Only a player can open the advent calendar.", NamedTextColor.RED));
        }
        return true;
    }

    private void reset(CommandSender sender, String label, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            sender.sendMessage(Component.text("You can't do that.", NamedTextColor.RED));
            return;
        }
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
            options.add("reset");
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
