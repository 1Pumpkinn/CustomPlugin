package net.rose.customplugin.command;

import net.rose.customplugin.api.registry.WeaponRegistry;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntFunction;

/**
 * /weapon <name> [player] - gives a custom weapon. It also hands out a few extra items (kill tokens, Peppermint Candy)
 * as /weapon <item> [player] [amount]. Those are not weapons: they are not registered, so they cost no weapon points.
 */
public final class WeaponCommand implements CommandExecutor, TabCompleter {

    private final WeaponRegistry weapons;

    /** Extra item id -> a stack of that many. */
    private final Map<String, IntFunction<ItemStack>> extras;

    public WeaponCommand(WeaponRegistry weapons, Map<String, IntFunction<ItemStack>> extras) {
        this.weapons = weapons;
        this.extras = extras;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length < 1) {
            sender.sendMessage(Component.text("Usage: /" + label + " <" + String.join("|", names())
                    + "> [player] [amount, items only]", NamedTextColor.RED));
            return true;
        }

        String name = args[0].toLowerCase(Locale.ROOT);
        IntFunction<ItemStack> extra = extras.get(name);
        if (extra == null && !weapons.has(name)) {
            sender.sendMessage(Component.text("Unknown weapon. Available: " + String.join(", ", names()),
                    NamedTextColor.RED));
            return true;
        }

        // For an extra item the amount may come last, with or without a player before it
        int amount = 1;
        boolean hasAmount = extra != null && args.length >= 2 && args[args.length - 1].matches("\\d{1,4}");
        if (hasAmount) amount = Math.clamp(Integer.parseInt(args[args.length - 1]), 1, 64);

        Player target;
        if (args.length >= (hasAmount ? 3 : 2)) {
            target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(Component.text("Player not found: " + args[1], NamedTextColor.RED));
                return true;
            }
        } else if (sender instanceof Player player) {
            target = player;
        } else {
            sender.sendMessage(Component.text("Specify a player: /" + label + " " + args[0] + " <player>",
                    NamedTextColor.RED));
            return true;
        }

        // Full inventory -> the leftover drops at the target's feet
        Map<Integer, ItemStack> leftover = target.getInventory().addItem(
                extra != null ? extra.apply(amount) : weapons.create(name));
        for (ItemStack stack : leftover.values()) {
            target.getWorld().dropItemNaturally(target.getLocation(), stack);
        }

        sender.sendMessage(Component.text("Gave " + (extra != null ? amount + "x " : "") + name + " to " + target.getName(),
                NamedTextColor.GREEN));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            for (String name : names()) {
                if (name.startsWith(prefix)) out.add(name);
            }
        } else if (args.length == 2) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(p.getName());
            }
        }
        return out;
    }

    private List<String> names() {
        List<String> names = new ArrayList<>(weapons.ids());
        names.addAll(extras.keySet());
        return names;
    }
}
