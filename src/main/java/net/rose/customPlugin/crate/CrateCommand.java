package net.rose.customPlugin.crate;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.util.ColorText;
import net.rose.customPlugin.util.WeaponRewards;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /crate: create crates, set their names (color codes work, including &#RRGGBB), add rewards from your hand, bind the
 * block you are looking at and hand out keys. Needs customplugin.crate.admin.
 */
public final class CrateCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN = "customplugin.crate.admin";
    private static final List<String> SUBCOMMANDS = List.of("create", "delete", "list", "info", "setname", "setkeyname",
            "addreward", "removereward", "setweight", "set", "unset", "give", "giveall", "preview", "reload");

    private final CrateManager crates;
    private final CrateOpener opener;

    public CrateCommand(CrateManager crates, CrateOpener opener) {
        this.crates = crates;
        this.opener = opener;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            send(sender, "You can't do that.", NamedTextColor.RED);
            return true;
        }
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "create" -> create(sender, args);
            case "delete" -> delete(sender, args);
            case "list" -> list(sender);
            case "info" -> info(sender, args);
            case "setname" -> rename(sender, args, false);
            case "setkeyname" -> rename(sender, args, true);
            case "addreward" -> addReward(sender, args);
            case "removereward" -> removeReward(sender, args);
            case "setweight" -> setWeight(sender, args);
            case "set" -> bindBlock(sender, args);
            case "unset" -> unbindBlock(sender);
            case "give" -> give(sender, args);
            case "giveall" -> giveAll(sender, args);
            case "preview" -> preview(sender, args);
            case "reload" -> {
                crates.load();
                send(sender, "Reloaded crates.yml (" + crates.all().size() + " crates).", NamedTextColor.GREEN);
            }
            default -> {
                send(sender, "Usage: /" + label + " <create|delete|list|info|setname|setkeyname|addreward|removereward|setweight|set|unset|give|giveall|preview|reload>",
                        NamedTextColor.YELLOW);
                send(sender, "Names take color codes: &6, &l and hex like &#CD7F32.", NamedTextColor.GRAY);
            }
        }
        return true;
    }

    // ---- crates -----------------------------------------------------------------------------------------------------

    private void create(CommandSender sender, String[] args) {
        if (args.length < 2) {
            send(sender, "Usage: /crate create <id>", NamedTextColor.YELLOW);
            return;
        }
        if (!CrateManager.validId(args[1].toLowerCase(Locale.ROOT))) {
            send(sender, "The id can only have letters, numbers, - and _ (up to 32).", NamedTextColor.RED);
            return;
        }
        Crate crate = crates.create(args[1]);
        if (crate == null) {
            send(sender, "There is already a crate called " + args[1].toLowerCase(Locale.ROOT) + ".", NamedTextColor.RED);
            return;
        }
        send(sender, "Created crate " + crate.id() + ". Next: /crate setname " + crate.id() + " <name>, /crate addreward "
                + crate.id() + " <weight> with the item in your hand, then /crate set " + crate.id() + " on a block.",
                NamedTextColor.GREEN);
    }

    private void delete(CommandSender sender, String[] args) {
        if (args.length < 2 || !crates.delete(args[1])) {
            send(sender, "There is no such crate.", NamedTextColor.RED);
            return;
        }
        send(sender, "Deleted crate " + args[1].toLowerCase(Locale.ROOT) + ".", NamedTextColor.GREEN);
    }

    private void list(CommandSender sender) {
        if (crates.all().isEmpty()) {
            send(sender, "There are no crates. Make one with /crate create <id>.", NamedTextColor.YELLOW);
            return;
        }
        for (Crate crate : crates.all()) {
            sender.sendMessage(Component.text(crate.id() + ": ", NamedTextColor.GOLD).append(ColorText.parse(crate.name()))
                    .append(Component.text(" (" + crate.rewards().size() + " rewards, " + crate.blocks().size() + " blocks)",
                            NamedTextColor.GRAY)));
        }
    }

    private void info(CommandSender sender, String[] args) {
        Crate crate = args.length < 2 ? null : crates.get(args[1]);
        if (crate == null) {
            send(sender, "There is no such crate.", NamedTextColor.RED);
            return;
        }
        sender.sendMessage(Component.text("Crate " + crate.id() + ": ", NamedTextColor.GOLD).append(ColorText.parse(crate.name())));
        sender.sendMessage(Component.text("Key: ", NamedTextColor.GRAY).append(ColorText.parse(crate.keyName())));
        sender.sendMessage(Component.text("Blocks: " + crate.blocks().size(), NamedTextColor.GRAY));
        int index = 1;
        for (CrateReward reward : crate.rewards()) {
            ItemStack item = reward.item();
            sender.sendMessage(Component.text(index++ + ". ", NamedTextColor.DARK_GRAY)
                    .append(Component.text(item.getAmount() + "x " + item.getType().name().toLowerCase(Locale.ROOT), NamedTextColor.WHITE))
                    .append(Component.text(" weight " + trim(reward.weight()) + " (" + String.format(Locale.ROOT, "%.2f", crate.chancePercent(reward)) + "%)",
                            NamedTextColor.GRAY)));
        }
    }

    private void rename(CommandSender sender, String[] args, boolean key) {
        Crate crate = args.length < 3 ? null : crates.get(args[1]);
        if (crate == null) {
            send(sender, "Usage: /crate " + (key ? "setkeyname" : "setname") + " <id> <name with color codes>", NamedTextColor.YELLOW);
            return;
        }
        String text = String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length));
        if (key) crate.setKeyName(text);
        else crate.setName(text);
        crates.save();
        sender.sendMessage(Component.text(key ? "Key name: " : "Crate name: ", NamedTextColor.GREEN).append(ColorText.parse(text)));
    }

    // ---- rewards ----------------------------------------------------------------------------------------------------

    private void addReward(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            send(sender, "Only a player can do that (it uses the item in your hand).", NamedTextColor.RED);
            return;
        }
        Crate crate = args.length < 2 ? null : crates.get(args[1]);
        Double weight = args.length < 3 ? Double.valueOf(1.0) : parseWeight(args[2]);
        if (crate == null || weight == null) {
            send(sender, "Usage: /crate addreward <id> [weight] with the item in your main hand (weight is a number above 0).", NamedTextColor.YELLOW);
            return;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType() == Material.AIR || hand.isEmpty()) {
            send(sender, "Hold the reward in your main hand.", NamedTextColor.RED);
            return;
        }
        crate.rewards().add(new CrateReward(hand, weight));
        crates.save();
        send(sender, "Added " + hand.getAmount() + "x " + hand.getType().name().toLowerCase(Locale.ROOT) + " to " + crate.id()
                + " with weight " + trim(weight) + " (reward #" + crate.rewards().size() + ").", NamedTextColor.GREEN);
    }

    private void removeReward(CommandSender sender, String[] args) {
        Crate crate = args.length < 3 ? null : crates.get(args[1]);
        Integer index = args.length < 3 ? null : parseIndex(args[2], crate);
        if (crate == null || index == null) {
            send(sender, "Usage: /crate removereward <id> <number from /crate info>", NamedTextColor.YELLOW);
            return;
        }
        crate.rewards().remove((int) index);
        crates.save();
        send(sender, "Removed reward #" + (index + 1) + ".", NamedTextColor.GREEN);
    }

    private void setWeight(CommandSender sender, String[] args) {
        Crate crate = args.length < 4 ? null : crates.get(args[1]);
        Integer index = args.length < 4 ? null : parseIndex(args[2], crate);
        Double weight = args.length < 4 ? null : parseWeight(args[3]);
        if (crate == null || index == null || weight == null) {
            send(sender, "Usage: /crate setweight <id> <number from /crate info> <weight>", NamedTextColor.YELLOW);
            return;
        }
        crate.rewards().set(index, crate.rewards().get(index).withWeight(weight));
        crates.save();
        send(sender, "Reward #" + (index + 1) + " now has weight " + trim(weight) + " ("
                + String.format(Locale.ROOT, "%.2f", crate.chancePercent(crate.rewards().get(index))) + "%).", NamedTextColor.GREEN);
    }

    private static Double parseWeight(String text) {
        try {
            double value = Double.parseDouble(text);
            return value > 0 && Double.isFinite(value) ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The 0-based index of reward number {@code text} (1-based as shown), or null if it is not one. */
    private static Integer parseIndex(String text, Crate crate) {
        if (crate == null) return null;
        try {
            int number = Integer.parseInt(text);
            return number >= 1 && number <= crate.rewards().size() ? number - 1 : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ---- blocks -----------------------------------------------------------------------------------------------------

    private void bindBlock(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            send(sender, "Only a player can do that.", NamedTextColor.RED);
            return;
        }
        Crate crate = args.length < 2 ? null : crates.get(args[1]);
        if (crate == null) {
            send(sender, "Usage: /crate set <id> while looking at the block (up to 6 blocks away).", NamedTextColor.YELLOW);
            return;
        }
        Block block = player.getTargetBlockExact(6);
        if (block == null || block.getType() == Material.AIR) {
            send(sender, "Look at a block (up to 6 blocks away).", NamedTextColor.RED);
            return;
        }
        crates.bind(crate, block);
        sender.sendMessage(Component.text("That block now opens ", NamedTextColor.GREEN).append(ColorText.parse(crate.name()))
                .append(Component.text(".", NamedTextColor.GREEN)));
    }

    private void unbindBlock(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            send(sender, "Only a player can do that.", NamedTextColor.RED);
            return;
        }
        Block block = player.getTargetBlockExact(6);
        Crate crate = block == null ? null : crates.unbind(block);
        if (crate == null) {
            send(sender, "That block is not a crate.", NamedTextColor.RED);
            return;
        }
        send(sender, "That block no longer opens " + crate.id() + ".", NamedTextColor.GREEN);
    }

    // ---- keys and preview -------------------------------------------------------------------------------------------

    private void give(CommandSender sender, String[] args) {
        Player target = args.length < 3 ? null : Bukkit.getPlayerExact(args[1]);
        Crate crate = args.length < 3 ? null : crates.get(args[2]);
        int amount = args.length < 4 ? 1 : parseAmount(args[3]);
        if (target == null || crate == null || amount < 1) {
            send(sender, "Usage: /crate give <player> <id> [amount] (the player has to be online).", NamedTextColor.YELLOW);
            return;
        }
        giveKeys(target, crate, amount);
        sender.sendMessage(Component.text("Gave " + amount + " ", NamedTextColor.GREEN).append(ColorText.parse(crate.keyName()))
                .append(Component.text(" to " + target.getName() + ".", NamedTextColor.GREEN)));
    }

    private void giveAll(CommandSender sender, String[] args) {
        Crate crate = args.length < 2 ? null : crates.get(args[1]);
        int amount = args.length < 3 ? 1 : parseAmount(args[2]);
        if (crate == null || amount < 1) {
            send(sender, "Usage: /crate giveall <id> [amount]", NamedTextColor.YELLOW);
            return;
        }
        for (Player online : Bukkit.getOnlinePlayers()) giveKeys(online, crate, amount);
        sender.sendMessage(Component.text("Gave " + amount + " ", NamedTextColor.GREEN).append(ColorText.parse(crate.keyName()))
                .append(Component.text(" to everyone online.", NamedTextColor.GREEN)));
    }

    private void giveKeys(Player player, Crate crate, int amount) {
        List<ItemStack> keys = new ArrayList<>();
        int left = amount;
        while (left > 0) {
            int stack = Math.min(64, left);
            keys.add(crates.createKey(crate, stack));
            left -= stack;
        }
        WeaponRewards.give(player, keys);
        player.sendMessage(Component.text("You received " + amount + " ", NamedTextColor.GRAY).append(ColorText.parse(crate.keyName()))
                .append(Component.text(".", NamedTextColor.GRAY)));
    }

    private static int parseAmount(String text) {
        try {
            int amount = Integer.parseInt(text);
            return Math.min(amount, 2304);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void preview(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            send(sender, "Only a player can do that.", NamedTextColor.RED);
            return;
        }
        Crate crate = args.length < 2 ? null : crates.get(args[1]);
        if (crate == null) {
            send(sender, "Usage: /crate preview <id>", NamedTextColor.YELLOW);
            return;
        }
        opener.preview(player, crate);
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------

    private static String trim(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.2f", value);
    }

    private static void send(CommandSender sender, String text, NamedTextColor color) {
        sender.sendMessage(Component.text(text, color));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (!sender.hasPermission(ADMIN)) return options;

        if (args.length == 1) {
            options.addAll(SUBCOMMANDS);
        } else if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            switch (sub) {
                case "delete", "info", "setname", "setkeyname", "addreward", "removereward", "setweight", "set", "giveall", "preview" ->
                        crates.all().forEach(crate -> options.add(crate.id()));
                case "give" -> Bukkit.getOnlinePlayers().forEach(p -> options.add(p.getName()));
                default -> {
                }
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            crates.all().forEach(crate -> options.add(crate.id()));
        }

        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(typed));
        return options;
    }
}
