package net.rose.customPlugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.item.armor.VerdantArmor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /verdant <helmet|chestplate|leggings|boots|set> [player] - gives a piece of the Verdant armor, or all four. */
public final class VerdantCommand implements CommandExecutor, TabCompleter {

    private static final String SET = "set";

    private final VerdantArmor armor;

    public VerdantCommand(VerdantArmor armor) {
        this.armor = armor;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length < 1) {
            sender.sendMessage(Component.text("Usage: /" + label + " <" + String.join("|", options()) + "> [player]",
                    NamedTextColor.RED));
            return true;
        }

        String name = args[0].toLowerCase(Locale.ROOT);
        List<VerdantArmor.Piece> pieces = new ArrayList<>();
        if (name.equals(SET)) {
            pieces.addAll(List.of(VerdantArmor.Piece.values()));
        } else {
            VerdantArmor.Piece piece = VerdantArmor.Piece.byId(name);
            if (piece == null) {
                sender.sendMessage(Component.text("Unknown piece. Available: " + String.join(", ", options()),
                        NamedTextColor.RED));
                return true;
            }
            pieces.add(piece);
        }

        Player target;
        if (args.length >= 2) {
            target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(Component.text("Player not found: " + args[1], NamedTextColor.RED));
                return true;
            }
        } else if (sender instanceof Player player) {
            target = player;
        } else {
            sender.sendMessage(Component.text("Specify a player: /" + label + " " + args[0] + " <player>",
                    NamedTextColor.RED));
            return true;
        }

        for (VerdantArmor.Piece piece : pieces) {
            for (ItemStack leftover : target.getInventory().addItem(armor.create(piece)).values()) {
                target.getWorld().dropItem(target.getLocation(), leftover);
            }
        }
        sender.sendMessage(Component.text("Gave " + (name.equals(SET) ? "the Verdant set" : "a Verdant " + name)
                + " to " + target.getName(), VerdantArmor.COLOR));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return options().stream().filter(option -> option.startsWith(prefix)).toList();
        }
        return List.of();
    }

    private static List<String> options() {
        List<String> options = new ArrayList<>();
        for (VerdantArmor.Piece piece : VerdantArmor.Piece.values()) options.add(piece.id());
        options.add(SET);
        return options;
    }
}
