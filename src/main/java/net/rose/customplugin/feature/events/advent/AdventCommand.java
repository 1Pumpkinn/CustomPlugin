package net.rose.customplugin.feature.events.advent;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /advent opens the calendar, like /shop. Players can't type it (see {@link net.rose.customplugin.feature.shop.ShopCommandGuard}):
 * the gingerbread house NPC ({@link AdventNpc}) opens it for them, or the console runs /advent &lt;player&gt;.
 * Closing doors again is /adventnpc reset (see {@link AdventNpcCommand}).
 */
public final class AdventCommand implements CommandExecutor {

    private final AdventMenu menu;

    public AdventCommand(AdventMenu menu) {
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
