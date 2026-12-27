package net.rose.customplugin.feature.contracts;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /contracts opens the daily contracts menu, like /shop. Players can't type it (see
 * {@link net.rose.customplugin.feature.shop.ShopCommandGuard}): the Contracts NPC runs it for them, or the console runs
 * /contracts &lt;player&gt;. Give the NPC the command {@code contracts} (run as the player) or {@code contracts %player%}
 * (run as the console), depending on how the NPC plugin lets you add commands.
 */
public final class ContractCommand implements CommandExecutor {

    private final ContractMenu menu;

    public ContractCommand(ContractMenu menu) {
        this.menu = menu;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player player) {
            menu.open(player);
            return true;
        }

        if (args.length < 1) {
            sender.sendMessage(Component.text("Usage: /" + label + " <player>", NamedTextColor.RED));
            return true;
        }
        Player target = sender.getServer().getPlayerExact(args[0]);
        if (target == null) {
            sender.sendMessage(Component.text("That player is not online.", NamedTextColor.RED));
            return true;
        }
        menu.open(target);
        return true;
    }
}
