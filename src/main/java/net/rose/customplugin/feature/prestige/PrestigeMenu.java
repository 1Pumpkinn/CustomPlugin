package net.rose.customplugin.feature.prestige;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customplugin.api.registry.WeaponRegistry;
import net.rose.customplugin.feature.killeffect.KillEffects;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** /prestige: goals and rank up, plus the Prestige Token shop. /prestige set &lt;player&gt; &lt;level&gt; for admins. */
public final class PrestigeMenu implements Listener, CommandExecutor, TabCompleter {

    private static final String ADMIN = "customplugin.prestige.admin";

    private static final String[] ROMAN = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};

    /** Columns that keep 1 to 7 items centred in a row. */
    private static final int[][] COLUMNS = {
            {4}, {3, 5}, {2, 4, 6}, {1, 3, 5, 7}, {2, 3, 4, 5, 6}, {1, 2, 3, 5, 6, 7}, {1, 2, 3, 4, 5, 6, 7}};

    private static final int[] SHOP_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34};

    private static final class Holder implements InventoryHolder {
        private final Map<Integer, Runnable> actions = new HashMap<>();
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final Prestige prestige;
    private final KillEffects effects;
    private final WeaponRegistry registry;

    public PrestigeMenu(Prestige prestige, KillEffects effects, WeaponRegistry registry) {
        this.prestige = prestige;
        this.effects = effects;
        this.registry = registry;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 3 && args[0].equalsIgnoreCase("set") && sender.hasPermission(ADMIN)) {
            Player target = Bukkit.getPlayerExact(args[1]);
            int level;
            try {
                level = Integer.parseInt(args[2]);
            } catch (NumberFormatException e) {
                level = -1;
            }
            if (target == null || level < 0 || level > prestige.maxLevel()) {
                sender.sendMessage(Component.text("Usage: /prestige set <online player> <0-" + prestige.maxLevel() + ">",
                        NamedTextColor.RED));
                return true;
            }
            prestige.setLevel(target, level);
            sender.sendMessage(Component.text(target.getName() + " is now Prestige " + level, NamedTextColor.GREEN));
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("reset") && sender.hasPermission(ADMIN)) {
            OfflinePlayer target = args.length == 2 ? Bukkit.getOfflinePlayerIfCached(args[1]) : null;
            if (target == null) {
                sender.sendMessage(Component.text("Usage: /prestige reset <player who has joined>", NamedTextColor.RED));
                return true;
            }
            prestige.reset(target.getUniqueId());
            Player online = target.getPlayer();
            if (online != null) {
                online.closeInventory(); // an open prestige menu would still show the old numbers
                online.sendMessage(Component.text("Your prestige has been reset.", NamedTextColor.RED));
            }
            sender.sendMessage(Component.text("Reset the prestige of " + args[1], NamedTextColor.GREEN));
            return true;
        }
        if (sender instanceof Player player) openMain(player);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1 && sender.hasPermission(ADMIN)) return List.of("set", "reset");
        return args.length == 2 ? null : List.of();
    }

    private void openMain(Player player) {
        PrestigeData data = prestige.data(player);
        List<Prestige.Goal> goals = prestige.goals(player);
        boolean maxed = goals.isEmpty();
        boolean ready = !maxed && goals.stream().allMatch(Prestige.Goal::done);
        Holder holder = create("Prestige", 3);

        putProfile(holder, player, data, goals);
        putGoals(holder, player, goals);

        List<Component> rankLore = new ArrayList<>();
        rankLore.add(Component.empty());
        if (maxed) {
            rankLore.add(line("You are at the highest prestige", NamedTextColor.GRAY));
        } else {
            rankLore.add(line("Rewards", NamedTextColor.GOLD));
            prestige.rewardText(data.level + 1)
                    .forEach(text -> rankLore.add(line(" • " + text, NamedTextColor.GRAY)));
            rankLore.add(Component.empty());
            rankLore.add(line(ready ? "▶ Click to prestige" : "✘ Finish every goal first",
                    ready ? NamedTextColor.YELLOW : NamedTextColor.RED));
        }
        Material rankIcon = maxed ? Material.DRAGON_EGG : ready ? Material.NETHER_STAR : Material.GRAY_DYE;
        Component rankName = maxed ? title("Max Prestige", NamedTextColor.GOLD)
                : title("Next: Prestige " + roman(data.level + 1), ready ? NamedTextColor.GREEN : NamedTextColor.RED);
        put(holder, 22, item(rankIcon, rankName, rankLore, ready), () -> {
            if (prestige.rankUp(player)) openMain(player);
        });

        put(holder, 24, tokenItem(title("Prestige Shop", NamedTextColor.GREEN), List.of(
                Component.empty(),
                stat("Prestige Tokens", data.tokens),
                Component.empty(),
                line("▶ Click to browse", NamedTextColor.YELLOW))),
                () -> openShop(player));
        holder.inventory.setItem(20, perksItem(player, data.level));
        player.openInventory(holder.inventory);
    }

    /** Lasting perks from every level reached, added together. */
    private ItemStack perksItem(Player player, int level) {
        List<Component> lore = new ArrayList<>();
        lore.add(Component.empty());
        if (level == 0) {
            lore.add(line("None yet", NamedTextColor.GRAY));
        } else {
            lore.add(stat("Kill effect points", prestige.effectPoints(player)));
            List<Component> discounts = new ArrayList<>();
            for (int tier = 1; tier <= 3; tier++) {
                int off = prestige.discount(player, tier);
                if (off > 0) discounts.add(line(" • Tier " + tier + ": " + off + " kill tokens off", NamedTextColor.GRAY));
            }
            if (!discounts.isEmpty()) {
                lore.add(Component.empty());
                lore.add(line("Weapon discounts", NamedTextColor.GOLD));
                lore.addAll(discounts);
            }
        }
        return item(Material.ENCHANTED_BOOK, title("Your Perks", NamedTextColor.AQUA), lore, false);
    }

    /** The player's head: current standing and how far along the next level is. */
    private void putProfile(Holder holder, Player player, PrestigeData data, List<Prestige.Goal> goals) {
        List<Component> lore = new ArrayList<>();
        lore.add(Component.empty());
        lore.add(stat("Prestige", (data.level == 0 ? "None" : roman(data.level)) + " / " + roman(prestige.maxLevel())));
        if (!goals.isEmpty()) {
            double progress = goals.stream()
                    .mapToDouble(goal -> Math.min(1.0, (double) goal.have() / goal.need())).average().orElse(0);
            long done = goals.stream().filter(Prestige.Goal::done).count();
            lore.add(Component.empty());
            lore.add(line("Progress to Prestige " + roman(data.level + 1), NamedTextColor.GRAY));
            lore.add(bar(progress));
            lore.add(line(done + "/" + goals.size() + " goals complete", NamedTextColor.GRAY));
        }
        lore.add(Component.empty());
        lore.add(stat("Prestige Tokens", data.tokens));
        lore.add(stat("Kill effect points left", effects.pointsLeft(player)));

        ItemStack head = item(Material.PLAYER_HEAD, title(player.getName(), NamedTextColor.GOLD), lore, false);
        if (head.getItemMeta() instanceof SkullMeta skull) {
            skull.setOwningPlayer(player);
            head.setItemMeta(skull);
        }
        holder.inventory.setItem(4, head);
    }

    /** One item per goal in the middle row; the weapon challenge is folded into a single item. */
    private void putGoals(Holder holder, Player player, List<Prestige.Goal> goals) {
        List<ItemStack> items = new ArrayList<>();
        List<Prestige.Goal> challenge = new ArrayList<>();
        for (Prestige.Goal goal : goals) {
            if (goal.weapon() != null) {
                challenge.add(goal);
                continue;
            }
            List<Component> extra = new ArrayList<>();
            // The shop weapon goal lists what is still missing.
            if (goal.icon() == Material.CHEST && !goal.done()) {
                List<String> unused = prestige.unusedWeapons(player);
                extra.add(line("Still to use", NamedTextColor.WHITE));
                for (int i = 0; i < unused.size(); i += 3) {
                    extra.add(line(String.join(", ", unused.subList(i, Math.min(i + 3, unused.size()))),
                            NamedTextColor.GRAY));
                }
            }
            items.add(goalItem(goal.icon(), goal.label(), goal.have(), goal.need(), extra));
        }
        if (!challenge.isEmpty()) {
            long done = challenge.stream().filter(Prestige.Goal::done).count();
            List<Component> extra = new ArrayList<>();
            challenge.forEach(goal -> extra.add(line((goal.done() ? "✔ " : "✘ ") + goal.label(),
                    goal.done() ? NamedTextColor.GREEN : NamedTextColor.GRAY)));
            items.add(goalItem(Material.DIAMOND_SWORD, "Weapon Challenge", done, challenge.size(), extra));
        }
        int shown = Math.min(items.size(), COLUMNS.length);
        for (int i = 0; i < shown; i++) {
            holder.inventory.setItem(9 + COLUMNS[shown - 1][i], items.get(i));
        }
    }

    private static ItemStack goalItem(Material icon, String label, long have, long need, List<Component> extra) {
        boolean done = have >= need;
        List<Component> lore = new ArrayList<>();
        lore.add(Component.empty());
        lore.add(bar((double) have / need));
        lore.add(stat("Progress", Math.min(have, need) + "/" + need));
        if (!extra.isEmpty()) {
            lore.add(Component.empty());
            lore.addAll(extra);
        }
        lore.add(Component.empty());
        lore.add(line(done ? "✔ Complete" : "✘ Not finished", done ? NamedTextColor.GREEN : NamedTextColor.RED));
        return item(icon, title(label, done ? NamedTextColor.GREEN : NamedTextColor.YELLOW), lore, done);
    }

    private void openShop(Player player) {
        PrestigeData data = prestige.data(player);
        Holder holder = create("Prestige Shop", 5);
        ConfigurationSection special = prestige.plugin.getConfig()
                .getConfigurationSection("prestige.special-weapons");
        int shown = 0;
        if (special != null) {
            for (String id : special.getKeys(false)) {
                ItemStack icon = registry.create(id);
                if (icon == null || shown >= SHOP_SLOTS.length) continue;
                int cost = special.getInt(id);
                List<Component> lore = new ArrayList<>(icon.lore() == null ? List.of() : icon.lore());
                lore.add(Component.empty());
                lore.add(stat("Price", cost + " Prestige Token(s)"));
                lore.add(line(data.tokens >= cost ? "▶ Click to buy" : "✘ Not enough tokens",
                        data.tokens >= cost ? NamedTextColor.YELLOW : NamedTextColor.RED));
                icon.lore(lore);
                put(holder, SHOP_SLOTS[shown++], icon, () -> {
                    if (data.tokens < cost) deny(player, "Not enough Prestige Tokens");
                    else if (player.getInventory().firstEmpty() < 0) deny(player, "Your inventory is full");
                    else {
                        data.tokens -= cost;
                        player.getInventory().addItem(registry.createOrThrow(id));
                        prestige.store.save(data);
                        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
                        openShop(player);
                    }
                });
            }
        }
        if (shown == 0) {
            holder.inventory.setItem(22, item(Material.BARRIER, title("Nothing for sale yet", NamedTextColor.RED),
                    List.of(line("Check back later", NamedTextColor.GRAY)), false));
        }
        put(holder, 39, item(Material.ARROW, title("Back", NamedTextColor.YELLOW), List.of(), false),
                () -> openMain(player));
        holder.inventory.setItem(41, tokenItem(title("Your Balance", NamedTextColor.GOLD),
                List.of(stat("Prestige Tokens", data.tokens))));
        player.openInventory(holder.inventory);
    }

    /** A menu with a plain dark background. */
    private Holder create(String name, int rows) {
        Holder holder = new Holder();
        holder.inventory = Bukkit.createInventory(holder, rows * 9, Component.text(name, NamedTextColor.DARK_GRAY));
        ItemStack filler = pane(Material.BLACK_STAINED_GLASS_PANE);
        for (int slot = 0; slot < rows * 9; slot++) holder.inventory.setItem(slot, filler);
        return holder;
    }

    private static void put(Holder holder, int slot, ItemStack item, Runnable action) {
        holder.inventory.setItem(slot, item);
        holder.actions.put(slot, action);
    }

    private static ItemStack pane(Material material) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setHideTooltip(true);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack item(Material material, Component name, List<Component> lore, boolean glint) {
        return decorate(new ItemStack(material), name, lore, glint);
    }

    /** An item showing the Prestige Token texture from the resource pack. */
    private ItemStack tokenItem(Component name, List<Component> lore) {
        ItemStack token = item(Material.SUNFLOWER, name, lore, false);
        ItemMeta meta = token.getItemMeta();
        meta.setItemModel(new NamespacedKey(prestige.plugin, "prestige_token"));
        token.setItemMeta(meta);
        return token;
    }

    private static ItemStack decorate(ItemStack item, Component name, List<Component> lore, boolean glint) {
        ItemMeta meta = item.getItemMeta();
        meta.displayName(name);
        meta.lore(lore);
        meta.setEnchantmentGlintOverride(glint);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_UNBREAKABLE,
                ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        item.setItemMeta(meta);
        return item;
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private static Component title(String text, NamedTextColor color) {
        return line(text, color).decorate(TextDecoration.BOLD);
    }

    private static Component stat(String label, Object value) {
        return line(label + ": ", NamedTextColor.GRAY)
                .append(Component.text(String.valueOf(value), NamedTextColor.WHITE));
    }

    /** A ten-block progress bar with the percentage after it. */
    private static Component bar(double progress) {
        double clamped = Math.max(0, Math.min(1, progress));
        int filled = (int) (clamped * 10);
        return line("■".repeat(filled), NamedTextColor.GREEN)
                .append(Component.text("■".repeat(10 - filled), NamedTextColor.DARK_GRAY))
                .append(Component.text(" " + (int) (clamped * 100) + "%", NamedTextColor.GRAY));
    }

    private static String roman(int level) {
        return level >= 1 && level <= ROMAN.length ? ROMAN[level - 1] : String.valueOf(level);
    }

    private static void deny(Player player, String reason) {
        player.sendActionBar(Component.text(reason, NamedTextColor.RED));
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder holder)) return;
        event.setCancelled(true);
        if (!holder.inventory.equals(event.getClickedInventory())) return;
        Runnable action = holder.actions.get(event.getSlot());
        // Next tick: opening another inventory from inside a click event is not safe.
        if (action != null) Bukkit.getScheduler().runTask(prestige.plugin, () -> {
            if (event.getWhoClicked().getOpenInventory().getTopInventory().getHolder() == holder) action.run();
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) event.setCancelled(true);
    }
}
