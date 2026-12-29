package net.rose.customplugin.feature.killeffect;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /killeffect: lists the effects you have the permission for, picks one (/killeffect &lt;name&gt;) or turns yours off
 * (/killeffect none). Admins (customplugin.killeffects.admin) can try any effect on themselves with
 * /killeffect preview &lt;name&gt;.
 */
public final class KillEffectCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN = "customplugin.killeffects.admin";

    private final KillEffects effects;

    private final KillEffectMenu menu;

    public KillEffectCommand(KillEffects effects, KillEffectMenu menu) {
        this.effects = effects;
        this.menu = menu;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only a player can use this.", NamedTextColor.RED));
            return true;
        }

        if (args.length >= 1 && args[0].equalsIgnoreCase("preview")) {
            preview(player, args);
            return true;
        }

        if (args.length == 0) {
            menu.open(player);
            return true;
        }

        List<KillEffect> available = effects.available(player);
        if (args[0].equalsIgnoreCase("list")) {
            list(player, available);
            return true;
        }

        String wanted = args[0].toLowerCase(Locale.ROOT);
        if (wanted.equals(KillEffects.NONE) || wanted.equals("off")) {
            effects.choose(player, KillEffects.NONE);
            player.sendMessage(Component.text("Your kill effect is off.", NamedTextColor.YELLOW));
            return true;
        }

        KillEffect effect = effects.byId(wanted);
        if (effect == null || !effects.canUse(player, effect)) {
            player.sendMessage(Component.text("You don't have a kill effect called '" + args[0] + "'.", NamedTextColor.RED));
            return true;
        }
        effects.choose(player, effect.id());
        player.sendMessage(Component.text("Your kill effect is now ", NamedTextColor.GREEN)
                .append(Component.text(effect.displayName(), NamedTextColor.GOLD)).append(Component.text(".")));
        return true;
    }

    private void list(Player player, List<KillEffect> available) {
        if (available.isEmpty()) {
            player.sendMessage(Component.text("You don't have any kill effects.", NamedTextColor.GRAY));
            return;
        }
        KillEffect active = effects.active(player);
        player.sendMessage(Component.text("Your kill effects (/killeffect <name>, /killeffect none):", NamedTextColor.YELLOW));
        for (KillEffect effect : available) {
            boolean on = effect == active;
            player.sendMessage(Component.text((on ? " > " : "   ") + effect.id(), on ? NamedTextColor.GREEN : NamedTextColor.GRAY)
                    .append(Component.text(" - " + effect.displayName(), NamedTextColor.DARK_GRAY)));
        }
    }

    private void preview(Player player, String[] args) {
        if (!player.hasPermission(ADMIN)) {
            player.sendMessage(Component.text("You can't do that.", NamedTextColor.RED));
            return;
        }
        KillEffect effect = args.length >= 2 ? effects.byId(args[1]) : null;
        if (effect == null) {
            player.sendMessage(Component.text("Usage: /killeffect preview <name>", NamedTextColor.YELLOW));
            return;
        }
        // Plays a few blocks in front of you, as if you had just killed someone there.
        double yaw = Math.toRadians(player.getLocation().getYaw());
        Vector ahead = new Vector(-Math.sin(yaw), 0, Math.cos(yaw)).multiply(3);
        effect.play(player.getLocation().add(ahead), player, player);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (!(sender instanceof Player player)) return options;

        if (args.length == 1) {
            options.add("list");
            options.add(KillEffects.NONE);
            effects.available(player).forEach(effect -> options.add(effect.id()));
            if (player.hasPermission(ADMIN)) options.add("preview");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("preview") && player.hasPermission(ADMIN)) {
            effects.all().forEach(effect -> options.add(effect.id()));
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(typed));
        return options;
    }
}
