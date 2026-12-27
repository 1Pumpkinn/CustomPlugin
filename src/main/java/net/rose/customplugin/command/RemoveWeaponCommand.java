package net.rose.customPlugin.command;

import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.persistence.PersistentDataType;
import net.rose.customPlugin.util.AsyncFiles;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * /removeweapon <item> <player|all> - clears an item out of inventories and ender chests.
 *
 * <p>Online players are cleaned straight away (inventory, armor, offhand, cursor and ender chest). A player who is
 * offline can't have their inventory edited safely, so the removal is saved in {@code pending-removals.yml} and
 * applied when they next join. The item can be any registered weapon or armor piece, or {@code peppermintcandy}.
 * Items lying in chests or on the ground are not touched.
 */
public final class RemoveWeaponCommand implements CommandExecutor, TabCompleter, Listener {

    /** Section of pending-removals.yml: item id -> when it was last removed from everyone. */
    private static final String EVERYONE = "everyone";

    private final JavaPlugin plugin;
    /** item id -> whether a stack is that item. */
    private final Map<String, Predicate<ItemStack>> matchers = new LinkedHashMap<>();
    /** Shared storage outside players' inventories (team vaults): removes matches and returns how many. */
    private final List<ToIntFunction<Predicate<ItemStack>>> storages = new ArrayList<>();
    private final File pendingFile;
    private final YamlConfiguration pending;

    public RemoveWeaponCommand(JavaPlugin plugin) {
        this.plugin = plugin;
        this.pendingFile = new File(plugin.getDataFolder(), "pending-removals.yml");
        this.pending = YamlConfiguration.loadConfiguration(pendingFile);
    }

    /** Adds an item the command can remove. Ids are lower case. */
    public void addMatcher(String id, Predicate<ItemStack> matcher) {
        matchers.put(id.toLowerCase(Locale.ROOT), matcher);
    }

    public void addStorage(ToIntFunction<Predicate<ItemStack>> storage) {
        storages.add(storage);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(Component.text("Usage: /" + label + " <" + String.join("|", matchers.keySet())
                    + "> <player|all>", NamedTextColor.RED));
            return true;
        }
        String id = args[0].toLowerCase(Locale.ROOT);
        Predicate<ItemStack> matcher = matchers.get(id);
        if (matcher == null) {
            sender.sendMessage(Component.text("Unknown item. Available: " + String.join(", ", matchers.keySet()),
                    NamedTextColor.RED));
            return true;
        }

        if (args[1].equalsIgnoreCase("all")) {
            int items = 0;
            int players = 0;
            // One server-wide entry instead of one per offline player: listing everyone who ever joined is slow.
            long time = System.currentTimeMillis();
            pending.set(EVERYONE + "." + id, time);
            for (Player online : Bukkit.getOnlinePlayers()) {
                int removed = clean(online, matcher);
                if (removed > 0) {
                    items += removed;
                    players++;
                }
                markCleaned(online, id, time);
            }
            save();
            int stored = 0;
            for (ToIntFunction<Predicate<ItemStack>> storage : storages) stored += storage.applyAsInt(matcher);
            sender.sendMessage(Component.text("Removed " + stored + " " + id + " from team vaults.", NamedTextColor.GREEN));
            sender.sendMessage(Component.text("Removed " + items + " " + id + " from " + players
                    + " online player(s). Offline players will be cleaned when they next join.",
                    NamedTextColor.GREEN));
            return true;
        }

        Player target = Bukkit.getPlayerExact(args[1]);
        if (target != null) {
            int removed = clean(target, matcher);
            sender.sendMessage(Component.text("Removed " + removed + " " + id + " from " + target.getName() + ".",
                    NamedTextColor.GREEN));
            return true;
        }
        OfflinePlayer offline = Bukkit.getOfflinePlayerIfCached(args[1]);
        if (offline == null || !offline.hasPlayedBefore()) {
            sender.sendMessage(Component.text("Player not found: " + args[1], NamedTextColor.RED));
            return true;
        }
        queue(offline.getUniqueId(), id);
        save();
        sender.sendMessage(Component.text(args[1] + " is offline; " + id + " will be removed when they next join.",
                NamedTextColor.YELLOW));
        return true;
    }

    /** Takes every matching stack out of the player's inventory, armor, offhand, cursor and ender chest. */
    private int clean(Player player, Predicate<ItemStack> matcher) {
        int removed = clearInventory(player.getInventory(), matcher);
        removed += clearInventory(player.getEnderChest(), matcher);
        ItemStack cursor = player.getItemOnCursor();
        if (matcher.test(cursor)) {
            removed += cursor.getAmount();
            player.setItemOnCursor(null);
        }
        return removed;
    }

    private int clearInventory(Inventory inventory, Predicate<ItemStack> matcher) {
        int removed = 0;
        ItemStack[] contents = inventory.getContents(); // for a player this includes armor and the offhand
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack stack = contents[slot];
            if (stack != null && matcher.test(stack)) {
                removed += stack.getAmount();
                inventory.setItem(slot, null);
            }
        }
        return removed;
    }

    private void queue(UUID uuid, String id) {
        String path = uuid.toString();
        List<String> ids = new ArrayList<>(pending.getStringList(path));
        if (!ids.contains(id)) ids.add(id);
        pending.set(path, ids);
    }

    private void save() {
        AsyncFiles.write(plugin, pendingFile, pending.saveToString());
    }

    /** Applies the removals that were waiting for this player. */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        applyEveryone(player);

        String path = player.getUniqueId().toString();
        List<String> ids = pending.getStringList(path);
        if (ids.isEmpty()) return;
        for (String id : ids) {
            Predicate<ItemStack> matcher = matchers.get(id);
            if (matcher != null) clean(player, matcher);
        }
        pending.set(path, null);
        save();
    }

    /** Server-wide removals made while this player was away, each applied to them once. */
    private void applyEveryone(Player player) {
        ConfigurationSection everyone = pending.getConfigurationSection(EVERYONE);
        if (everyone == null) return;
        for (String id : everyone.getKeys(false)) {
            long time = everyone.getLong(id);
            Predicate<ItemStack> matcher = matchers.get(id);
            if (matcher == null || player.getFirstPlayed() >= time) continue; // joined after it: nothing to take
            Long cleaned = player.getPersistentDataContainer().get(cleanedKey(id), PersistentDataType.LONG);
            if (cleaned != null && cleaned >= time) continue;
            clean(player, matcher);
            markCleaned(player, id, time);
        }
    }

    private void markCleaned(Player player, String id, long time) {
        player.getPersistentDataContainer().set(cleanedKey(id), PersistentDataType.LONG, time);
    }

    private NamespacedKey cleanedKey(String id) {
        return new NamespacedKey(plugin, "removed_" + id);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            for (String id : matchers.keySet()) {
                if (id.startsWith(prefix)) out.add(id);
            }
        } else if (args.length == 2) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            if ("all".startsWith(prefix)) out.add("all");
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(p.getName());
            }
        }
        return out;
    }
}
