package net.rose.customPlugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.api.registry.DisabledWeapons;
import net.rose.customPlugin.api.registry.WeaponRegistry;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /customweapon disable|enable &lt;weapon&gt; and /customweapon list - switches a weapon out of the shop, fishing and the
 * random / named rewards of contracts and events, and stops existing copies from being used (see {@link DisabledWeapons}).
 */
public final class CustomWeaponCommand implements CommandExecutor, TabCompleter {

    private final WeaponRegistry weapons;
    private final DisabledWeapons disabled;

    public CustomWeaponCommand(WeaponRegistry weapons, DisabledWeapons disabled) {
        this.weapons = weapons;
        this.disabled = disabled;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("list")) {
            sender.sendMessage(disabled.all().isEmpty()
                    ? Component.text("No weapons are disabled.", NamedTextColor.GRAY)
                    : Component.text("Disabled weapons: " + String.join(", ", disabled.all()), NamedTextColor.YELLOW));
            return true;
        }

        boolean disable = args.length >= 1 && args[0].equalsIgnoreCase("disable");
        boolean enable = args.length >= 1 && args[0].equalsIgnoreCase("enable");
        if ((!disable && !enable) || args.length < 2) {
            sender.sendMessage(Component.text("Usage: /" + label + " <disable|enable> <weapon>  or  /" + label + " list",
                    NamedTextColor.RED));
            return true;
        }

        String id = args[1].toLowerCase(Locale.ROOT);
        if (!weapons.has(id)) {
            sender.sendMessage(Component.text("Unknown weapon. Available: " + String.join(", ", weapons.ids()),
                    NamedTextColor.RED));
            return true;
        }

        if (disable) {
            sender.sendMessage(disabled.disable(id)
                    ? Component.text(id + " is now disabled: not in the shop, fishing or rewards, and existing copies can't be used.", NamedTextColor.GREEN)
                    : Component.text(id + " is already disabled.", NamedTextColor.YELLOW));
        } else {
            sender.sendMessage(disabled.enable(id)
                    ? Component.text(id + " is enabled again.", NamedTextColor.GREEN)
                    : Component.text(id + " was not disabled.", NamedTextColor.YELLOW));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("disable", "enable", "list")) {
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            }
        } else if (args.length == 2 && !args[0].equalsIgnoreCase("list")) {
            boolean enable = args[0].equalsIgnoreCase("enable");
            String prefix = args[1].toLowerCase(Locale.ROOT);
            for (String id : enable ? disabled.all() : weapons.ids()) {
                if (id.startsWith(prefix)) out.add(id);
            }
        }
        return out;
    }
}
