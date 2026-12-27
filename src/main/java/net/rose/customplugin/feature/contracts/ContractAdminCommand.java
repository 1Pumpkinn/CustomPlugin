package net.rose.customplugin.feature.contracts;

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
 * /contractadmin info|reroll|complete &lt;player&gt; [number]: for testing. Players never type /contracts, so this is
 * the way to look at someone's contracts, deal them a fresh set, or finish one. Needs customplugin.contracts.admin.
 */
public final class ContractAdminCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN = "customplugin.contracts.admin";

    private final ContractManager contracts;

    public ContractAdminCommand(ContractManager contracts) {
        this.contracts = contracts;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            sender.sendMessage(Component.text("You can't do that.", NamedTextColor.RED));
            return true;
        }
        if (args.length < 2) {
            usage(sender, label);
            return true;
        }
        Player target = sender.getServer().getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(Component.text("That player is not online.", NamedTextColor.RED));
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "info" -> {
                List<ContractManager.Active> list = contracts.daily(target).contracts();
                sender.sendMessage(Component.text(target.getName() + "'s contracts today:", NamedTextColor.YELLOW));
                for (int i = 0; i < list.size(); i++) {
                    ContractManager.Active active = list.get(i);
                    String state = active.claimed() ? "claimed" : contracts.isDone(active) ? "done" : "in progress";
                    sender.sendMessage(Component.text((i + 1) + ". " + active.type().title() + " - "
                            + (long) active.progress() + "/" + contracts.target(active.type()) + " (" + state + ")",
                            NamedTextColor.GRAY));
                }
            }
            case "reroll" -> {
                contracts.reroll(target);
                sender.sendMessage(Component.text("Dealt " + target.getName() + " a new set of contracts.", NamedTextColor.GREEN));
            }
            case "complete" -> {
                int number = args.length >= 3 ? parse(args[2]) : 0;
                if (number < 1 || !contracts.forceComplete(target, number - 1)) {
                    sender.sendMessage(Component.text("Usage: /" + label + " complete <player> <contract number>", NamedTextColor.RED));
                    return true;
                }
                sender.sendMessage(Component.text("Finished contract " + number + " for " + target.getName() + ".", NamedTextColor.GREEN));
            }
            default -> usage(sender, label);
        }
        return true;
    }

    private void usage(CommandSender sender, String label) {
        sender.sendMessage(Component.text("Usage: /" + label + " <info|reroll|complete> <player> [contract number]", NamedTextColor.YELLOW));
    }

    private static int parse(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (!sender.hasPermission(ADMIN)) return options;

        if (args.length == 1) {
            options.addAll(List.of("info", "reroll", "complete"));
        } else if (args.length == 2) {
            sender.getServer().getOnlinePlayers().forEach(player -> options.add(player.getName()));
        } else if (args.length == 3 && args[0].equalsIgnoreCase("complete")) {
            for (int i = 1; i <= ContractManager.MAX_PER_DAY; i++) options.add(String.valueOf(i));
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(typed));
        return options;
    }
}
