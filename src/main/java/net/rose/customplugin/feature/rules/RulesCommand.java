package net.rose.customplugin.feature.rules;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /rules (alias /rule), and for admins /rules edit | reload | reset &lt;player|all&gt;. */
public final class RulesCommand implements CommandExecutor, TabCompleter {

    private final JavaPlugin plugin;
    private final RulesStore store;
    private final RulesDialogs dialogs;
    private final RulesListener listener;

    public RulesCommand(JavaPlugin plugin, RulesStore store, RulesDialogs dialogs, RulesListener listener) {
        this.plugin = plugin;
        this.store = store;
        this.dialogs = dialogs;
        this.listener = listener;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || !sender.hasPermission(RulesDialogs.ADMIN_PERMISSION)) {
            if (!(sender instanceof Player player)) {
                send(sender, "Only players can open the rules.", NamedTextColor.RED);
            } else if (store.hasAccepted(player.getUniqueId())) {
                dialogs.showRules(player);
            } else {
                listener.require(player);
            }
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "edit" -> {
                if (sender instanceof Player player) dialogs.openEditor(player);
                else send(sender, "Only players can use the editor.", NamedTextColor.RED);
            }
            case "reload" -> {
                store.reload();
                send(sender, "rules.yml reloaded.", NamedTextColor.GREEN);
            }
            case "reset" -> reset(sender, label, args);
            default -> send(sender, "Usage: /" + label + " [edit|reload|reset <player|all>]", NamedTextColor.YELLOW);
        }
        return true;
    }

    /** Makes a player, or everyone, agree again: right away if online, otherwise on their next join. */
    private void reset(CommandSender sender, String label, String[] args) {
        if (args.length < 2) {
            send(sender, "Usage: /" + label + " reset <player|all>", NamedTextColor.YELLOW);
            return;
        }
        if (args[1].equalsIgnoreCase("all")) {
            store.forgetAll();
            plugin.getServer().getOnlinePlayers().forEach(listener::require);
            send(sender, "Everyone has to agree to the rules again.", NamedTextColor.GREEN);
            return;
        }
        OfflinePlayer target = plugin.getServer().getPlayerExact(args[1]);
        if (target == null) target = plugin.getServer().getOfflinePlayerIfCached(args[1]);
        if (target == null || !store.forget(target.getUniqueId())) {
            send(sender, args[1] + " hasn't agreed to the rules yet.", NamedTextColor.RED);
            return;
        }
        Player online = target.getPlayer();
        if (online != null) listener.require(online);
        send(sender, args[1] + " has to agree to the rules again.", NamedTextColor.GREEN);
    }

    private static void send(CommandSender sender, String text, NamedTextColor color) {
        sender.sendMessage(Component.text(text, color));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (!sender.hasPermission(RulesDialogs.ADMIN_PERMISSION)) return options;
        if (args.length == 1) {
            options.addAll(List.of("edit", "reload", "reset"));
        } else if (args.length == 2 && args[0].equalsIgnoreCase("reset")) {
            options.add("all");
            plugin.getServer().getOnlinePlayers().forEach(player -> options.add(player.getName()));
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(typed));
        return options;
    }
}
