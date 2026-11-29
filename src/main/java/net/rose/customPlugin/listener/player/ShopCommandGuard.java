package net.rose.customPlugin.listener.player;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;

/**
 * Stops players typing /shop in chat, while an NPC can still run it for them. A command typed in chat goes through
 * {@link PlayerCommandPreprocessEvent}; a command an NPC plugin runs for the player (performCommand, console, op) does
 * not, so only the typed one is cancelled here. The command itself stays open to everyone (customplugin.shop), which
 * is what lets the NPC's run work. Players with {@link #TYPE_PERMISSION} (ops) can still type it.
 */
public final class ShopCommandGuard implements Listener {

    public static final String TYPE_PERMISSION = "customplugin.shop.type";

    private final JavaPlugin plugin;

    public ShopCommandGuard(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (player.hasPermission(TYPE_PERMISSION)) return;

        String message = event.getMessage();
        String label = message.startsWith("/") ? message.substring(1) : message;
        int space = label.indexOf(' ');
        if (space >= 0) label = label.substring(0, space);
        label = label.toLowerCase(Locale.ROOT);

        // Whatever this label would run (a bare /shop, its alias, or customplugin:shop), is it our /shop?
        Command ours = plugin.getCommand("shop");
        Command typed = plugin.getServer().getCommandMap().getCommand(label);
        if (ours == null || typed != ours) return;

        event.setCancelled(true);
        player.sendMessage(Component.text("Use the shop NPC to open the shop.", NamedTextColor.RED));
    }
}
