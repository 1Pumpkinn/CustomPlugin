package net.rose.customPlugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.item.pickaxe.MoleMiner;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

/** /toggle mole - turns the Moler Miner's 1x2 mining on or off for you. */
public final class ToggleCommand implements CommandExecutor, TabCompleter {

    private static final List<String> OPTIONS = List.of("mole");

    private final MoleMiner moleMiner;

    public ToggleCommand(MoleMiner moleMiner) {
        this.moleMiner = moleMiner;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only players can use /" + label, NamedTextColor.RED));
            return true;
        }
        if (args.length < 1 || !args[0].equalsIgnoreCase("mole")) {
            player.sendMessage(Component.text("Usage: /" + label + " mole", NamedTextColor.RED));
            return true;
        }

        boolean on = moleMiner.toggleMole(player);
        player.sendMessage(Component.text("Mole mining (1x2) is now " + (on ? "ON" : "OFF"),
                on ? NamedTextColor.GREEN : NamedTextColor.GRAY));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        return OPTIONS.stream().filter(option -> option.startsWith(prefix)).toList();
    }
}
