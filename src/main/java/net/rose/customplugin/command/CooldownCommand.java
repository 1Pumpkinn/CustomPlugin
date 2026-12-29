package net.rose.customplugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.api.cooldown.CooldownBars;
import net.rose.customplugin.listener.EgapListener;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /cooldown [player] - resets ability, golden apple, mace and shield cooldowns, for testing. */
public final class CooldownCommand implements CommandExecutor, TabCompleter {

    private final CooldownBars cooldowns;
    private final EgapListener egap;

    public CooldownCommand(CooldownBars cooldowns, EgapListener egap) {
        this.cooldowns = cooldowns;
        this.egap = egap;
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

        cooldowns.reset(target);
        egap.reset(target);
        target.setCooldown(Material.MACE, 0);
        target.setCooldown(Material.SHIELD, 0);

        sender.sendMessage(Component.text("Reset cooldowns for " + target.getName(), NamedTextColor.GREEN));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(p.getName());
            }
        }
        return out;
    }
}
