package net.rose.customplugin.feature.events.ticket;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.feature.events.EventManager;
import net.rose.customplugin.feature.events.ServerEvent;
import net.rose.customplugin.util.WeaponRewards;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /eventticket get [amount] [event]  and  /eventticket give &lt;player&gt; [amount] [event]. The event is an event id
 * (capture, supplydrop) or "random" (the default: starts whichever event is not running). Needs
 * customplugin.eventticket.admin.
 */
public final class EventTicketCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN = "customplugin.eventticket.admin";
    private static final int MAX_AMOUNT = 64;

    private final EventTicket ticket;
    private final EventManager manager;

    public EventTicketCommand(EventTicket ticket, EventManager manager) {
        this.ticket = ticket;
        this.manager = manager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            sender.sendMessage(Component.text("You can't do that.", NamedTextColor.RED));
            return true;
        }
        if (args.length == 0) return usage(sender, label);

        Player target;
        int next; // index of the amount argument
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "get" -> {
                if (!(sender instanceof Player self)) {
                    sender.sendMessage(Component.text("Only a player can get one, use give <player>.", NamedTextColor.RED));
                    return true;
                }
                target = self;
                next = 1;
            }
            case "give" -> {
                if (args.length < 2) return usage(sender, label);
                target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    sender.sendMessage(Component.text("That player is not online.", NamedTextColor.RED));
                    return true;
                }
                next = 2;
            }
            default -> {
                return usage(sender, label);
            }
        }

        int amount = 1;
        if (args.length > next) {
            try {
                amount = Integer.parseInt(args[next]);
            } catch (NumberFormatException e) {
                sender.sendMessage(Component.text("The amount must be a whole number.", NamedTextColor.RED));
                return true;
            }
            if (amount < 1 || amount > MAX_AMOUNT) {
                sender.sendMessage(Component.text("The amount must be 1 to " + MAX_AMOUNT + ".", NamedTextColor.RED));
                return true;
            }
        }

        String eventId = EventTicket.RANDOM;
        String eventName = "";
        if (args.length > next + 1 && !args[next + 1].equalsIgnoreCase(EventTicket.RANDOM)) {
            ServerEvent event = manager.byId(args[next + 1]);
            if (event == null) {
                sender.sendMessage(Component.text("There is no event called '" + args[next + 1] + "'.", NamedTextColor.RED));
                return true;
            }
            eventId = event.id();
            eventName = event.displayName();
        }

        WeaponRewards.give(target, List.of(ticket.create(eventId, eventName, amount)));
        sender.sendMessage(Component.text("Gave " + amount + " Event Ticket" + (amount == 1 ? "" : "s") + " ("
                + (EventTicket.RANDOM.equals(eventId) ? "random event" : eventName) + ") to " + target.getName() + ".",
                NamedTextColor.GREEN));
        return true;
    }

    private boolean usage(CommandSender sender, String label) {
        sender.sendMessage(Component.text("Usage: /" + label + " get [amount] [event]  |  /" + label
                + " give <player> [amount] [event]", NamedTextColor.YELLOW));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (!sender.hasPermission(ADMIN)) return options;

        if (args.length == 1) {
            options.addAll(List.of("get", "give"));
        } else if (args[0].equalsIgnoreCase("give") && args.length == 2) {
            Bukkit.getOnlinePlayers().forEach(player -> options.add(player.getName()));
        } else {
            int eventArg = args[0].equalsIgnoreCase("give") ? 4 : 3;
            if (args.length == eventArg) {
                options.add(EventTicket.RANDOM);
                manager.events().forEach(event -> options.add(event.id()));
            }
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(typed));
        return options;
    }
}
