package net.rose.customplugin.feature.crate;

import net.rose.customplugin.util.AsyncFiles;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Crate prizes (and keys) that did not fit in a player's inventory, kept per player in crate-claims.yml until they
 * take them from the claim menu (/claim). Saved on every change, so a restart or crash never loses one.
 */
public final class CrateClaims {

    /** One waiting item: what it is, what it came from (plain text, e.g. "bronze crate") and when it was added. */
    public record Entry(UUID id, ItemStack item, String source, long added) {

        public Entry {
            item = item.clone();
        }

        @Override
        public ItemStack item() {
            return item.clone();
        }
    }

    private final JavaPlugin plugin;
    private final File file;
    private final Map<UUID, List<Entry>> pending = new HashMap<>();

    public CrateClaims(JavaPlugin plugin) {
        this(plugin, "crate-claims.yml");
    }

    /** A separate store with its own file, for another kind of reward. */
    public CrateClaims(JavaPlugin plugin, String fileName) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), fileName);
        load();
    }

    private void load() {
        pending.clear();
        if (!file.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection players = yaml.getConfigurationSection("claims");
        if (players == null) return;
        for (String playerKey : players.getKeys(false)) {
            UUID player;
            try {
                player = UUID.fromString(playerKey);
            } catch (IllegalArgumentException e) {
                continue;
            }
            ConfigurationSection saved = players.getConfigurationSection(playerKey);
            if (saved == null) continue;
            List<Entry> entries = new ArrayList<>();
            for (String entryKey : saved.getKeys(false)) {
                ConfigurationSection entry = saved.getConfigurationSection(entryKey);
                if (entry == null) continue;
                UUID id;
                try {
                    id = UUID.fromString(entryKey);
                } catch (IllegalArgumentException e) {
                    continue;
                }
                ItemStack item = CrateManager.decode(entry.getString("item"));
                if (item == null) {
                    plugin.getLogger().warning(file.getName() + ": an item of " + playerKey + " could not be read, skipped.");
                    continue;
                }
                entries.add(new Entry(id, item, entry.getString("source", "a crate"), entry.getLong("added")));
            }
            entries.sort(Comparator.comparingLong(Entry::added));
            if (!entries.isEmpty()) pending.put(player, entries);
        }
    }

    /** Writes everything to disk. */
    public void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, List<Entry>> player : pending.entrySet()) {
            for (Entry entry : player.getValue()) {
                String path = "claims." + player.getKey() + "." + entry.id();
                yaml.set(path + ".item", CrateManager.encode(entry.item()));
                yaml.set(path + ".source", entry.source());
                yaml.set(path + ".added", entry.added());
            }
        }
        AsyncFiles.write(plugin, file, yaml.saveToString());
    }

    /** What is waiting for the player, oldest first. */
    public List<Entry> get(UUID player) {
        return new ArrayList<>(pending.getOrDefault(player, List.of()));
    }

    /** How many items are waiting for the player. */
    public int count(UUID player) {
        return pending.getOrDefault(player, List.of()).size();
    }

    /** Keeps the item for the player until they claim it. */
    public void add(UUID player, ItemStack item, String source) {
        addQuietly(player, item, source);
        save();
    }

    private void addQuietly(UUID player, ItemStack item, String source) {
        addQuietly(player, item, source, System.currentTimeMillis());
    }

    private void addQuietly(UUID player, ItemStack item, String source, long added) {
        if (item == null || item.isEmpty()) return;
        pending.computeIfAbsent(player, id -> new ArrayList<>()).add(new Entry(UUID.randomUUID(), item, source, added));
    }

    /**
     * An entry was (partly) handed over: takes it off the list and keeps what is left of it, if anything, as new
     * entries that keep its place in the list. One save for all of it.
     */
    public void settle(UUID player, Entry handed, Collection<ItemStack> leftovers) {
        List<Entry> entries = pending.get(player);
        if (entries != null) {
            entries.removeIf(entry -> entry.id().equals(handed.id()));
            if (entries.isEmpty()) pending.remove(player);
        }
        for (ItemStack rest : leftovers) addQuietly(player, rest, handed.source(), handed.added());
        if (pending.containsKey(player)) pending.get(player).sort(Comparator.comparingLong(Entry::added));
        save();
    }

    /**
     * Gives the player the item. Whatever does not fit in their inventory is kept for the claim menu instead of
     * being dropped on the floor. Returns true when all of it went into the inventory.
     */
    public boolean deliver(Player player, ItemStack item, String source) {
        return deliverAll(player, List.of(item), source);
    }

    /** Same as {@link #deliver} for several items: one save and one "inventory full" message for all of them. */
    public boolean deliverAll(Player player, Collection<ItemStack> items, String source) {
        boolean waiting = false;
        for (ItemStack item : items) {
            if (item == null || item.isEmpty()) continue;
            for (ItemStack rest : player.getInventory().addItem(item.clone()).values()) {
                addQuietly(player.getUniqueId(), rest, source);
                waiting = true;
            }
        }
        if (!waiting) return true;

        save();
        player.sendMessage(Component.text("Your inventory is full! ", NamedTextColor.RED)
                .append(Component.text("The reward is waiting for you, use /claim to collect it.", NamedTextColor.YELLOW)));
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.8f);
        return false;
    }
}
