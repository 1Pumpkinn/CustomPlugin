package net.rose.customplugin.feature.fishing;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.feature.crate.editor.CrateEditor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /fishLootable: opens the fishing loot table in the crate editor's GUI (the same menus, anvil prompts and
 * permission as /crate). "list" prints the table and "reload" re-reads fishing-loot.yml.
 */
public final class FishLootableCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN = "customplugin.crate.admin";

    private final FishingLoot fishing;
    private final CrateEditor editor;

    public FishLootableCommand(FishingLoot fishing, CrateEditor editor) {
        this.fishing = fishing;
        this.editor = editor;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            send(sender, "You can't do that.", NamedTextColor.RED);
            return true;
        }
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "" -> {
                if (sender instanceof Player player) {
                    editor.openFishing(player);
                } else {
                    send(sender, "The editor is for players. Use /" + label + " list or reload from the console.", NamedTextColor.YELLOW);
                }
            }
            case "reload" -> {
                editor.closeAll();
                fishing.load();
                send(sender, "Reloaded fishing-loot.yml (" + fishing.size() + " entries).", NamedTextColor.GREEN);
            }
            case "list" -> {
                send(sender, "Fishing loot (" + fishing.size() + " entries):", NamedTextColor.GOLD);
                for (int i = 0; i < fishing.size(); i++) {
                    LootEntry entry = fishing.get(i);
                    String what = switch (entry.kind()) {
                        case KILL_TOKEN -> "Kill Tokens";
                        case CRATE_KEY -> "key of crate " + entry.crateId() + (fishing.usable(entry) ? "" : " (no such crate!)");
                        default -> entry.item().getType().name().toLowerCase(Locale.ROOT).replace('_', ' ')
                                + (entry.item().hasItemMeta() ? " (custom)" : "");
                    };
                    send(sender, (i + 1) + ". " + what + " x" + entry.amountText() + " - "
                            + String.format(Locale.ROOT, "%.2f", fishing.chancePercent(entry)) + "%", NamedTextColor.GRAY);
                }
            }
            default -> send(sender, "Usage: /" + label + " [list|reload]", NamedTextColor.YELLOW);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (sender.hasPermission(ADMIN) && args.length == 1) options.addAll(List.of("list", "reload"));
        return options;
    }

    private static void send(CommandSender sender, String text, NamedTextColor color) {
        sender.sendMessage(Component.text(text, color));
    }
}
