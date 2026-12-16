package net.rose.customPlugin.crate;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.crate.animation.CrateAnimation;
import net.rose.customPlugin.crate.animation.CrateAnimations;
import net.rose.customPlugin.crate.editor.CrateEditor;
import net.rose.customPlugin.util.ColorText;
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
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * /crate: create crates, set their names (color codes work, including &#RRGGBB), add rewards from your hand, bind the
 * block you are looking at and hand out keys. Needs customplugin.crate.admin.
 */
public final class CrateCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN = "customplugin.crate.admin";
    private static final List<String> SUBCOMMANDS = List.of("editor", "create", "delete", "list", "info", "setname", "setkeyname",
            "addreward", "removereward", "setweight", "setrarity", "setanimation", "animations", "sethologram", "addguarantee",
            "removeguarantee", "opens", "resetopens", "set", "unset", "give", "giveall", "preview", "reload");

    private final CrateManager crates;
    private final CrateOpener opener;
    private final CrateEditor editor;

    public CrateCommand(CrateManager crates, CrateOpener opener, CrateEditor editor) {
        this.crates = crates;
        this.opener = opener;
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
            case "", "editor", "edit" -> openEditor(sender, args);
            case "create" -> create(sender, args);
            case "delete" -> delete(sender, args);
            case "list" -> list(sender);
            case "info" -> info(sender, args);
            case "setname" -> rename(sender, args, false);
            case "setkeyname" -> rename(sender, args, true);
            case "addreward" -> addReward(sender, args);
            case "removereward" -> removeReward(sender, args);
            case "setweight" -> setWeight(sender, args);
            case "setrarity" -> setRarity(sender, args);
            case "setanimation" -> setAnimation(sender, args);
            case "animations" -> animations(sender);
            case "sethologram" -> setHologram(sender, args);
            case "addguarantee" -> addGuarantee(sender, args);
            case "removeguarantee" -> removeGuarantee(sender, args);
            case "opens" -> opens(sender, args);
            case "resetopens" -> resetOpens(sender, args);
            case "set" -> bindBlock(sender, args);
            case "unset" -> unbindBlock(sender);
            case "give" -> give(sender, args);
            case "giveall" -> giveAll(sender, args);
            case "preview" -> preview(sender, args);
            case "reload" -> {
                editor.closeAll();
                crates.load();
                send(sender, "Reloaded crates.yml (" + crates.all().size() + " crates).", NamedTextColor.GREEN);
            }
            default -> {
                send(sender, "Usage: /" + label + " <editor|create|delete|list|info|setname|setkeyname|addreward|removereward|setweight|setrarity|"
                        + "setanimation|animations|sethologram|addguarantee|removeguarantee|opens|resetopens|set|unset|give|giveall|preview|reload>",
                        NamedTextColor.YELLOW);
                send(sender, "Names take color codes: &6, &l and hex like &#CD7F32.", NamedTextColor.GRAY);
            }
        }
        return true;
    }

    /** /crate, /crate editor or /crate editor <id>: the in-game editor. Without a player it prints the usage. */
    private void openEditor(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            send(sender, "The editor is for players. Use /crate <create|delete|list|info|...> from the console.", NamedTextColor.YELLOW);
            return;
        }
        if (args.length >= 2) {
            Crate crate = crates.get(args[1]);
            if (crate == null) {
                send(sender, "There is no such crate.", NamedTextColor.RED);
                return;
            }
            editor.openCrate(player, crate);
        } else {
            editor.openList(player);
        }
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
        sender.sendMessage(Component.text("Blocks: " + crate.blocks().size() + ", animation: " + crate.animation()
                + ", hologram lines: " + crate.hologram().size(), NamedTextColor.GRAY));
        int index = 1;
        for (CrateReward reward : crate.rewards()) {
            ItemStack item = reward.item();
            sender.sendMessage(Component.text(index++ + ". ", NamedTextColor.DARK_GRAY)
                    .append(Component.text(item.getAmount() + "x " + item.getType().name().toLowerCase(Locale.ROOT), NamedTextColor.WHITE))
                    .append(Component.text(" weight " + trim(reward.weight()) + " (" + String.format(Locale.ROOT, "%.2f", crate.chancePercent(reward)) + "%) ",
                            NamedTextColor.GRAY))
                    .append(crate.rarityOf(reward).tag())
                    .append(Component.text(reward.rarity() == null ? " (auto)" : "", NamedTextColor.DARK_GRAY)));
        }
        index = 1;
        for (CrateGuarantee guarantee : crate.guarantees()) {
            ItemStack item = guarantee.item();
            sender.sendMessage(Component.text("Guarantee " + index++ + ": ", NamedTextColor.DARK_GRAY)
                    .append(Component.text(item.getAmount() + "x " + item.getType().name().toLowerCase(Locale.ROOT), NamedTextColor.WHITE))
                    .append(Component.text(guarantee.repeat() ? " every " + guarantee.opens() + " opens" : " on open #" + guarantee.opens(),
                            NamedTextColor.GRAY)));
        }
    }

    private void rename(CommandSender sender, String[] args, boolean key) {
        Crate crate = args.length < 3 ? null : crates.get(args[1]);
        if (crate == null) {
            send(sender, "Usage: /crate " + (key ? "setkeyname" : "setname") + " <id> <name with color codes>"
                    + (key ? " (or auto: the crate's name and colors)" : ""), NamedTextColor.YELLOW);
            return;
        }
        String text = String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length));
        if (key) crate.setKeyName(text);
        else crate.setName(text);
        crates.changed(crate);
        sender.sendMessage(Component.text(key ? "Key name: " : "Crate name: ", NamedTextColor.GREEN)
                .append(ColorText.parse(key ? crate.keyName() : text)));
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

    /** /crate setrarity <id> <number> <rarity|auto>. */
    private void setRarity(CommandSender sender, String[] args) {
        Crate crate = args.length < 4 ? null : crates.get(args[1]);
        Integer index = args.length < 4 ? null : parseIndex(args[2], crate);
        if (crate == null || index == null || !Rarity.isRarityOrAuto(args[3])) {
            send(sender, "Usage: /crate setrarity <id> <number from /crate info> <common|uncommon|rare|epic|legendary|auto>. "
                    + "Auto works the rarity out from the reward's chance.", NamedTextColor.YELLOW);
            return;
        }
        Rarity rarity = Rarity.parse(args[3]);
        crate.rewards().set(index, crate.rewards().get(index).withRarity(rarity));
        crates.save();
        sender.sendMessage(Component.text("Reward #" + (index + 1) + " is now ", NamedTextColor.GREEN)
                .append(crate.rarityOf(crate.rewards().get(index)).tag())
                .append(Component.text(rarity == null ? " (auto)." : ".", NamedTextColor.GREEN)));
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

    // ---- animation and hologram -------------------------------------------------------------------------------------

    private void setAnimation(CommandSender sender, String[] args) {
        Crate crate = args.length < 3 ? null : crates.get(args[1]);
        if (crate == null || !CrateAnimations.exists(args[2])) {
            send(sender, "Usage: /crate setanimation <id> <animation>. See /crate animations.", NamedTextColor.YELLOW);
            return;
        }
        crate.setAnimation(args[2].toLowerCase(Locale.ROOT));
        crates.save();
        send(sender, crate.id() + " now opens with the " + crate.animation() + " animation. Try it with a key.", NamedTextColor.GREEN);
    }

    private void animations(CommandSender sender) {
        for (CrateAnimation animation : CrateAnimations.all()) {
            sender.sendMessage(Component.text(animation.id() + ": ", NamedTextColor.GOLD)
                    .append(Component.text(animation.description(), NamedTextColor.GRAY)));
        }
    }

    /** /crate sethologram <id> <line | line | ...>, or "off". {name}, {key} and {rewards} are filled in. */
    private void setHologram(CommandSender sender, String[] args) {
        Crate crate = args.length < 3 ? null : crates.get(args[1]);
        if (crate == null) {
            send(sender, "Usage: /crate sethologram <id> <line 1 | line 2 | ...> (or off, or default). {name} {key} {rewards} work in lines.",
                    NamedTextColor.YELLOW);
            return;
        }
        String text = String.join(" ", Arrays.copyOfRange(args, 2, args.length)).trim();
        if (text.equalsIgnoreCase("off")) {
            crate.setHologram(List.of());
        } else if (text.equalsIgnoreCase("default")) {
            crate.setHologram(Crate.DEFAULT_HOLOGRAM);
        } else {
            List<String> lines = new ArrayList<>();
            for (String line : text.split("\\|")) {
                if (!line.isBlank()) lines.add(line.trim());
            }
            if (lines.isEmpty()) {
                send(sender, "Give at least one line, or off.", NamedTextColor.RED);
                return;
            }
            crate.setHologram(lines);
        }
        crates.changed(crate);
        send(sender, crate.hologram().isEmpty() ? "Hologram off for " + crate.id() + "." : "Hologram updated for " + crate.id() + ".",
                NamedTextColor.GREEN);
    }

    // ---- guaranteed rewards -----------------------------------------------------------------------------------------

    /** /crate addguarantee <id> <opens> [repeat] with the reward in hand. */
    private void addGuarantee(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            send(sender, "Only a player can do that (it uses the item in your hand).", NamedTextColor.RED);
            return;
        }
        Crate crate = args.length < 3 ? null : crates.get(args[1]);
        int opens = args.length < 3 ? -1 : parseAmount(args[2]);
        if (crate == null || opens < 1) {
            send(sender, "Usage: /crate addguarantee <id> <opens> [repeat] with the item in your main hand. "
                    + "Without repeat it is given on the player's <opens>-th opening only; with repeat on every <opens>-th.", NamedTextColor.YELLOW);
            return;
        }
        boolean repeat = args.length > 3 && args[3].equalsIgnoreCase("repeat");
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType() == Material.AIR || hand.isEmpty()) {
            send(sender, "Hold the reward in your main hand.", NamedTextColor.RED);
            return;
        }
        crate.guarantees().add(new CrateGuarantee(opens, repeat, hand));
        crates.save();
        send(sender, "Added a guaranteed " + hand.getType().name().toLowerCase(Locale.ROOT) + " "
                + (repeat ? "every " + opens + " opens" : "on open #" + opens) + " (guarantee #" + crate.guarantees().size() + ").",
                NamedTextColor.GREEN);
    }

    private void removeGuarantee(CommandSender sender, String[] args) {
        Crate crate = args.length < 3 ? null : crates.get(args[1]);
        int number = args.length < 3 ? -1 : parseAmount(args[2]);
        if (crate == null || number < 1 || number > crate.guarantees().size()) {
            send(sender, "Usage: /crate removeguarantee <id> <number from /crate info>", NamedTextColor.YELLOW);
            return;
        }
        crate.guarantees().remove(number - 1);
        crates.save();
        send(sender, "Removed guarantee #" + number + ".", NamedTextColor.GREEN);
    }

    /** /crate opens <player> [id]: how often a player opened crates. */
    private void opens(CommandSender sender, String[] args) {
        Player target = args.length < 2 ? null : Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            send(sender, "Usage: /crate opens <player> [id] (the player has to be online).", NamedTextColor.YELLOW);
            return;
        }
        UUID id = target.getUniqueId();
        if (args.length >= 3) {
            Crate crate = crates.get(args[2]);
            if (crate == null) {
                send(sender, "There is no such crate.", NamedTextColor.RED);
                return;
            }
            send(sender, target.getName() + " opened " + crate.id() + " " + crates.stats().get(id, crate.id()) + " times.", NamedTextColor.GRAY);
            return;
        }
        for (Crate crate : crates.all()) {
            send(sender, crate.id() + ": " + crates.stats().get(id, crate.id()), NamedTextColor.GRAY);
        }
    }

    private void resetOpens(CommandSender sender, String[] args) {
        Player target = args.length < 3 ? null : Bukkit.getPlayerExact(args[1]);
        Crate crate = args.length < 3 ? null : crates.get(args[2]);
        if (target == null || crate == null) {
            send(sender, "Usage: /crate resetopens <player> <id> (the player has to be online).", NamedTextColor.YELLOW);
            return;
        }
        crates.stats().reset(target.getUniqueId(), crate.id());
        send(sender, "Reset " + target.getName() + "'s opens of " + crate.id() + ".", NamedTextColor.GREEN);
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
        crates.claims().deliverAll(player, keys, crate.id() + " crate key");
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
                case "editor", "edit", "delete", "info", "setname", "setkeyname", "addreward", "removereward", "setweight", "setrarity", "setanimation",
                     "sethologram", "addguarantee", "removeguarantee", "set", "giveall", "preview" ->
                        crates.all().forEach(crate -> options.add(crate.id()));
                case "give", "opens", "resetopens" -> Bukkit.getOnlinePlayers().forEach(p -> options.add(p.getName()));
                default -> {
                }
            }
        } else if (args.length == 3) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "give", "opens", "resetopens" -> crates.all().forEach(crate -> options.add(crate.id()));
                case "setanimation" -> CrateAnimations.all().forEach(animation -> options.add(animation.id()));
                case "setrarity" -> {
                    Crate crate = crates.get(args[1]);
                    if (crate != null) for (int i = 1; i <= crate.rewards().size(); i++) options.add(String.valueOf(i));
                }
                case "sethologram" -> options.addAll(List.of("off", "default"));
                case "addguarantee" -> options.addAll(List.of("5", "10", "25", "50", "100"));
                default -> {
                }
            }
        } else if (args.length == 4 && args[0].equalsIgnoreCase("addguarantee")) {
            options.add("repeat");
        } else if (args.length == 4 && args[0].equalsIgnoreCase("setrarity")) {
            for (Rarity rarity : Rarity.values()) options.add(rarity.name().toLowerCase(Locale.ROOT));
            options.add("auto");
        }

        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(typed));
        return options;
    }
}
