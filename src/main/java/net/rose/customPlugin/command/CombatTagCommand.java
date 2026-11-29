package net.rose.customPlugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.listener.player.CombatListener;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

/** /combattag [player] - puts yourself (or another player) in combat, for testing and debugging. */
public final class CombatTagCommand implements CommandExecutor, TabCompleter {

    private final CombatListener combat;

    public CombatTagCommand(CombatListener combat) {
        this.combat = combat;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        Player target;
        if (args.length >= 1) {
            target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                sender.sendMessage(Component.text("Player not found: " + args[0], NamedTextColor.RED));
                return true;
            }
        } else if (sender instanceof Player player) {
            target = player;
        } else {
            sender.sendMessage(Component.text("Specify a player: /" + label + " <player>", NamedTextColor.RED));
            return true;
        }

        combat.tag(target);

        // tag() does nothing for creative/spectator players, bypass-permission holders, or when combat is disabled.
        if (!combat.isInCombat(target)) {
            sender.sendMessage(Component.text(target.getName() + " could not be put in combat (creative or "
                    + "spectator mode, the customplugin.combat.bypass permission, or combat.enabled is false).",
                    NamedTextColor.RED));
            return true;
        }

        sender.sendMessage(Component.text(target.getName() + " is in combat for " + combat.secondsLeft(target)
                + " seconds.", NamedTextColor.GREEN));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        return Bukkit.getOnlinePlayers().stream()
                .map(Player::getName)
                .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(prefix))
                .toList();
    }
}
