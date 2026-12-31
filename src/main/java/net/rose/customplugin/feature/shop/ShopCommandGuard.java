package net.rose.customplugin.feature.shop;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Stops everyone, ops included, typing /shop (or /armorshop) in chat, while an NPC can still run it for the player. A command typed
 * in chat goes through {@link PlayerCommandPreprocessEvent}; a command an NPC plugin runs for the player
 * (performCommand, console) does not, so only the typed one is cancelled here. The command itself stays open
 * (customplugin.shop), which is what lets the NPC's run work. It is also taken out of the tab list.
 */
public final class ShopCommandGuard implements Listener {

    private final JavaPlugin plugin;
    private final String commandName;
    private final String message;
    private final String adminPermission;
    private final Set<String> adminSubcommands;

    /** @param commandName the command to guard ("shop", "armorshop") */
    public ShopCommandGuard(JavaPlugin plugin, String commandName, String message) {
        this(plugin, commandName, message, null, Set.of());
    }

    /**
     * @param adminPermission  players with it see the command and can type the admin subcommands; null means nobody
     * @param adminSubcommands first arguments admins can still type ("set", "delete"), in lower case
     */
    public ShopCommandGuard(JavaPlugin plugin, String commandName, String message, String adminPermission,
                            Set<String> adminSubcommands) {
        this.plugin = plugin;
        this.commandName = commandName;
        this.message = message;
        this.adminPermission = adminPermission;
        this.adminSubcommands = adminSubcommands;
    }

    private boolean isAdmin(Player player) {
        return adminPermission != null && player.hasPermission(adminPermission);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        String command = event.getMessage().trim();
        String label = command.startsWith("/") ? command.substring(1).trim() : command;
        int space = label.indexOf(' ');
        if (space >= 0) label = label.substring(0, space);
        label = label.toLowerCase(Locale.ROOT);

        // Whatever this label would run (a bare /shop, its alias, or customplugin:shop), is it our /shop?
        Command ours = plugin.getCommand(commandName);
        Command typed = plugin.getServer().getCommandMap().getCommand(label);
        if (ours == null || typed != ours) return;

        String[] words = command.split("\\s+");
        if (isAdmin(player) && words.length > 1 && adminSubcommands.contains(words[1].toLowerCase(Locale.ROOT))) return;

        event.setCancelled(true);
        player.sendMessage(Component.text(message, NamedTextColor.RED));
    }

    @EventHandler
    public void onCommandList(PlayerCommandSendEvent event) {
        if (isAdmin(event.getPlayer())) return;
        Command ours = plugin.getCommand(commandName);
        if (ours == null) return;

        List<String> names = new ArrayList<>(ours.getAliases());
        names.add(ours.getName());
        for (String name : names) {
            event.getCommands().remove(name.toLowerCase(Locale.ROOT));
            event.getCommands().remove("customplugin:" + name.toLowerCase(Locale.ROOT));
        }
    }
}
