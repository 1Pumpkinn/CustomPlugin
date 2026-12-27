package net.rose.customplugin.feature.shop;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /shop and /armorshop - open a shop menu, where items are bought with kill tokens. Players can't type it (see
 * {@link net.rose.customplugin.feature.shop.ShopCommandGuard}); an NPC runs it for them, or the console runs
 * /shop &lt;player&gt; (for an NPC's console command).
 */
public final class ShopCommand implements CommandExecutor {

    private final ShopMenu menu;

    public ShopCommand(ShopMenu menu) {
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
