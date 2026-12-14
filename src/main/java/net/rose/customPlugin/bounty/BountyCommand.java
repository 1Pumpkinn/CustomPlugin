package net.rose.customPlugin.bounty;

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
 * /bountyboard spawn | remove | list | clear &lt;player&gt;: admin tools. Players use the board itself; clearing a
 * bounty gives everyone who put tokens on it their own back. Needs customplugin.bounty.admin.
 */
public final class BountyCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN = "customplugin.bounty.admin";

    private final BountyBoardNpc board;
    private final BountyManager bounties;

    public BountyCommand(BountyBoardNpc board, BountyManager bounties) {
        this.board = board;
        this.bounties = bounties;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            send(sender, "You can't do that.", NamedTextColor.RED);
            return true;
        }
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "spawn", "remove" -> {
                if (!(sender instanceof Player player)) {
                    send(sender, "Only a player can do that.", NamedTextColor.RED);
                } else if (action.equals("spawn")) {
                    Location feet = player.getLocation();
                    board.spawn(feet, feet.getYaw() + 180f); // facing whoever placed it
                    send(sender, "Placed the Bounty Board.", NamedTextColor.GREEN);
                } else if (board.removeNear(player.getLocation()) == 0) {
                    send(sender, "No Bounty Board within 6 blocks.", NamedTextColor.RED);
                } else {
                    send(sender, "Removed the Bounty Board. Bounties are kept.", NamedTextColor.GREEN);
                }
            }
            case "list" -> {
                List<BountyManager.Bounty> all = bounties.all();
                if (all.isEmpty()) send(sender, "There are no bounties.", NamedTextColor.YELLOW);
                for (BountyManager.Bounty bounty : all) {
                    send(sender, bounty.name() + ": " + bounty.total(), NamedTextColor.GOLD);
                }
            }
            case "clear" -> {
                BountyManager.Bounty found = args.length < 2 ? null : bounties.all().stream()
                        .filter(bounty -> bounty.name().equalsIgnoreCase(args[1]))
                        .findFirst().orElse(null);
                if (found == null) {
                    send(sender, "There is no bounty on that player.", NamedTextColor.RED);
                } else {
                    int refunded = bounties.refund(found.target());
                    send(sender, "Cleared the bounty on " + found.name() + " and refunded " + refunded + " Kill Tokens.",
                            NamedTextColor.GREEN);
                }
            }
            default -> send(sender, "Usage: /" + label + " <spawn|remove|list|clear <player>>", NamedTextColor.YELLOW);
        }
        return true;
    }

    private static void send(CommandSender sender, String text, NamedTextColor color) {
        sender.sendMessage(Component.text(text, color));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (!sender.hasPermission(ADMIN)) return options;
        if (args.length == 1) {
            options.addAll(List.of("spawn", "remove", "list", "clear"));
        } else if (args.length == 2 && args[0].equalsIgnoreCase("clear")) {
            bounties.all().forEach(bounty -> options.add(bounty.name()));
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(typed));
        return options;
    }
}
