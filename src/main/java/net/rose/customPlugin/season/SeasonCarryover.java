package net.rose.customPlugin.season;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponManager;
import net.rose.customPlugin.api.registry.WeaponRegistry;
import net.rose.customPlugin.util.WeaponRewards;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.ShulkerBox;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Keeps the limited weapons (the advent calendar and other seasonal weapons, see {@link CustomWeapon#limited()}) of
 * every player across a season reset.
 *
 * <p>While a season runs, every limited weapon a player is seen with (inventory, armor, offhand, cursor and ender chest)
 * is written to {@code season-carryover.yml} in the plugin folder: when they join, when they leave, when they open an
 * advent door and on {@code /season snapshot}. The list always matches what the player was last seen carrying: a
 * limited weapon they died with and never got back falls off it, and one they picked up from someone else goes on it,
 * so it is the weapon they hold at the end of the season that carries over (shulker boxes they carry are looked into).
 * Weapons an admin adds with {@code /season add} are kept apart and stay until {@code /season remove}.
 *
 * <p>{@code /season snapshot} also reads the saved player files ({@code playerdata/<uuid>.dat}) of everyone who is
 * offline: inventory, ender chest, armor and offhand slots, shulker boxes and bundles included. {@code /season end}
 * does the same and then locks the list, so the wipe of the world and the player data (done by the server owner, the
 * plugin folder is left alone) can't overwrite it. {@code /season start <number>} moves the server to the next season,
 * unlocks the list, and each player with weapons on it gets them back once, a moment after they join: put in a shulker
 * box (more than one if there are over 27) in their ender chest, because the player data was wiped.
 *
 * <p>The file looks like this:
 * <pre>
 * season: 2
 * locked: false
 * players:
 *   &lt;uuid&gt;:
 *     name: Tyrone
 *     season: 1        (the season the weapons were recorded in; only an older season than the current one is handed back)
 *     extra: []        (weapons added by hand with /season add)
 *     granted: 2       (the last season the weapons were handed back for)
 *     weapons: [santahat, krampusfork]
 * </pre>
 */
public final class SeasonCarryover implements Listener {

    private static final long GRANT_DELAY_TICKS = 40L;

    private final JavaPlugin plugin;
    private final WeaponManager weapons;
    private final WeaponRegistry registry;
    private final File file;
    private final YamlConfiguration data;

    public SeasonCarryover(JavaPlugin plugin, WeaponManager weapons, WeaponRegistry registry) {
        this.plugin = plugin;
        this.weapons = weapons;
        this.registry = registry;
        this.file = new File(plugin.getDataFolder(), "season-carryover.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    public int season() {
        return Math.max(1, data.getInt("season", 1));
    }

    /** The ids of every weapon that is carried over, in registration order. */
    public List<String> carriedIds() {
        List<String> ids = new ArrayList<>();
        for (CustomWeapon weapon : weapons.all()) {
            if (weapon.limited()) ids.add(weapon.id());
        }
        return ids;
    }

    public boolean isCarried(String id) {
        return carriedIds().contains(id.toLowerCase(Locale.ROOT));
    }

    public int recordedPlayers() {
        ConfigurationSection players = data.getConfigurationSection("players");
        return players == null ? 0 : players.getKeys(false).size();
    }

    /** Everything that will come back for the player: what they were seen carrying plus what an admin added by hand. */
    public List<String> weaponsOf(UUID uuid) {
        List<String> ids = seenOf(uuid);
        for (String id : data.getStringList(path(uuid) + ".extra")) {
            if (!ids.contains(id)) ids.add(id);
        }
        return ids;
    }

    private List<String> seenOf(UUID uuid) {
        return new ArrayList<>(data.getStringList(path(uuid) + ".weapons"));
    }

    public String nameOf(UUID uuid) {
        return data.getString(path(uuid) + ".name", uuid.toString());
    }

    public List<UUID> recordedUuids() {
        List<UUID> result = new ArrayList<>();
        ConfigurationSection players = data.getConfigurationSection("players");
        if (players == null) return result;
        for (String key : players.getKeys(false)) {
            try {
                result.add(UUID.fromString(key));
            } catch (IllegalArgumentException ignored) {
                // Not a player entry, leave it alone.
            }
        }
        return result;
    }

    public int pendingPlayers() {
        int pending = 0;
        for (UUID uuid : recordedUuids()) {
            if (isDue(uuid)) pending++;
        }
        return pending;
    }

    public boolean isDue(UUID uuid) {
        String base = path(uuid);
        if (weaponsOf(uuid).isEmpty()) return false;
        int current = season();
        return data.getInt(base + ".season", current) < current && data.getInt(base + ".granted", 0) < current;
    }

    public boolean isLocked() {
        return data.getBoolean("locked", false);
    }

    /** Stops the list from changing, so the player data wipe of a reset can't overwrite it. */
    public void lock() {
        data.set("locked", true);
        save();
    }

    public void unlock() {
        data.set("locked", false);
        save();
    }

    /**
     * Makes the player's list match the limited weapons they carry right now. Returns how many weapons were added or
     * dropped from it. Does nothing while the list is locked.
     */
    public int record(Player player) {
        if (isLocked()) return 0;
        int changes = apply(player.getUniqueId(), player.getName(), carriedBy(player));
        if (changes > 0) save();
        return changes;
    }

    /**
     * Writes down the limited weapons of every player: the online ones from what they carry right now, everyone else
     * from their saved player file. The result goes to {@code done} on the main thread. Works while the list is locked.
     */
    public void snapshotAll(Consumer<Snapshot> done) {
        Set<UUID> live = new HashSet<>();
        int changes = 0;
        for (Player online : Bukkit.getOnlinePlayers()) {
            live.add(online.getUniqueId());
            changes += apply(online.getUniqueId(), online.getName(), carriedBy(online));
        }
        save();

        int liveChanges = changes;
        List<File> files = playerDataFiles(live);
        List<PlayerDataScanner.Probe> probes = probes();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            Map<UUID, Set<String>> results = new LinkedHashMap<>();
            int failed = 0;
            for (File playerFile : files) {
                UUID uuid = uuidOf(playerFile);
                if (uuid == null) continue;
                try {
                    results.put(uuid, PlayerDataScanner.scan(playerFile, probes));
                } catch (IOException | RuntimeException e) {
                    failed++;
                    plugin.getLogger().warning("Could not read " + playerFile.getName() + " for the season carryover: " + e.getMessage());
                }
            }
            int unreadable = failed;
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                int offlineChanges = 0;
                for (Map.Entry<UUID, Set<String>> result : results.entrySet()) {
                    if (Bukkit.getPlayer(result.getKey()) != null) continue;
                    offlineChanges += apply(result.getKey(), null, result.getValue());
                }
                save();
                done.accept(new Snapshot(live.size(), results.size(), liveChanges + offlineChanges, unreadable));
            });
        });
    }

    /** Locks the list and writes down everyone's limited weapons. Run it before the wipe. */
    public void end(Consumer<Snapshot> done) {
        lock();
        snapshotAll(done);
    }

    private int apply(UUID uuid, String name, Set<String> found) {
        if (isDue(uuid)) return 0;
        List<String> before = seenOf(uuid);
        if (found.isEmpty() && before.isEmpty()) return 0;

        int changes = 0;
        for (String id : found) {
            if (!before.contains(id)) changes++;
        }
        for (String id : before) {
            if (!found.contains(id)) changes++;
        }
        if (changes == 0) return 0;

        String base = path(uuid);
        data.set(base + ".weapons", new ArrayList<>(found));
        String shown = name != null ? name : Bukkit.getOfflinePlayer(uuid).getName();
        if (shown != null) data.set(base + ".name", shown);
        if (!data.contains(base + ".season")) data.set(base + ".season", season());
        return changes;
    }

    private List<PlayerDataScanner.Probe> probes() {
        List<PlayerDataScanner.Probe> probes = new ArrayList<>();
        for (CustomWeapon weapon : weapons.all()) {
            if (!weapon.limited()) continue;
            probes.add(new PlayerDataScanner.Probe(weapon.id(), weapon.baseMaterial().getKey().toString(), weapon.key().toString()));
        }
        return probes;
    }

    private List<File> playerDataFiles(Set<UUID> skip) {
        List<File> files = new ArrayList<>();
        if (Bukkit.getWorlds().isEmpty()) return files;
        File world = Bukkit.getWorlds().get(0).getWorldFolder();
        for (File folder : new File[]{new File(world, "playerdata"), new File(world, "players/data")}) {
            File[] found = folder.listFiles((dir, fileName) -> fileName.endsWith(".dat"));
            if (found == null) continue;
            for (File playerFile : found) {
                UUID uuid = uuidOf(playerFile);
                if (uuid != null && !skip.contains(uuid)) files.add(playerFile);
            }
        }
        return files;
    }

    private static UUID uuidOf(File playerFile) {
        String fileName = playerFile.getName();
        try {
            return UUID.fromString(fileName.substring(0, fileName.length() - ".dat".length()));
        } catch (IllegalArgumentException | StringIndexOutOfBoundsException e) {
            return null;
        }
    }

    /** What a snapshot found: online players looked at, player files read, changes to the lists, files that could not be read. */
    public record Snapshot(int online, int files, int changes, int unreadable) {
    }

    /** Puts a weapon on a player's list by hand. It stays until it is removed by hand. Returns false if it was already there. */
    public boolean addManual(UUID uuid, String name, String id) {
        id = id.toLowerCase(Locale.ROOT);
        if (weaponsOf(uuid).contains(id)) return false;
        String base = path(uuid);
        List<String> extra = new ArrayList<>(data.getStringList(base + ".extra"));
        extra.add(id);
        data.set(base + ".extra", extra);
        if (name != null) data.set(base + ".name", name);
        if (!data.contains(base + ".season")) data.set(base + ".season", season());
        save();
        return true;
    }

    /** Takes a weapon off a player's list, whichever way it got there. Returns false if it was not there. */
    public boolean remove(UUID uuid, String id) {
        id = id.toLowerCase(Locale.ROOT);
        String base = path(uuid);
        List<String> seen = seenOf(uuid);
        List<String> extra = new ArrayList<>(data.getStringList(base + ".extra"));
        boolean removed = seen.remove(id);
        removed |= extra.remove(id);
        if (!removed) return false;
        data.set(base + ".weapons", seen);
        data.set(base + ".extra", extra);
        save();
        return true;
    }

    /**
     * Moves to the next season (the list is backed up first), unlocks the list and hands the weapons back to everyone
     * online. Returns null when it worked, otherwise why it did not.
     */
    public String start(int number) {
        if (number <= season()) return "The new season has to be above the current one (" + season() + ").";
        if (!isLocked()) {
            return "Run /season end before the wipe first. It saves everyone's limited weapons and locks the list, so the "
                    + "wiped player data can't overwrite it.";
        }
        try {
            Files.copy(file.toPath(), new File(plugin.getDataFolder(), "season-carryover-season" + season() + "-backup.yml").toPath(),
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not back up season-carryover.yml: " + e.getMessage());
        }
        data.set("season", number);
        data.set("locked", false);
        save();
        for (Player online : Bukkit.getOnlinePlayers()) grantLater(online);
        return null;
    }

    /** Called when an advent door is opened, so a reward is on the list even if the player never rejoins. */
    public void recordClaim(Player player, ItemStack item) {
        if (isLocked()) return;
        String id = idOf(item);
        if (id == null) return;
        UUID uuid = player.getUniqueId();
        List<String> seen = seenOf(uuid);
        if (seen.contains(id)) return;
        seen.add(id);
        String base = path(uuid);
        data.set(base + ".weapons", seen);
        data.set(base + ".name", player.getName());
        if (!data.contains(base + ".season")) data.set(base + ".season", season());
        save();
    }

    public synchronized void save() {
        try {
            File folder = file.getParentFile();
            if (folder != null && !folder.exists() && !folder.mkdirs()) {
                plugin.getLogger().warning("Could not create " + folder + " to save the season carryover.");
                return;
            }
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save season-carryover.yml: " + e.getMessage());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        grantLater(player);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) record(player);
        }, GRANT_DELAY_TICKS + 20L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        record(event.getPlayer());
    }

    private void grantLater(Player player) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) grant(player);
        }, GRANT_DELAY_TICKS);
    }

    private void grant(Player player) {
        UUID uuid = player.getUniqueId();
        if (!isDue(uuid)) return;

        Set<String> alreadyCarried = carriedBy(player);
        List<ItemStack> items = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (String id : weaponsOf(uuid)) {
            if (alreadyCarried.contains(id)) continue;
            ItemStack item = registry.create(id);
            if (item == null) continue;
            items.add(item);
            CustomWeapon weapon = weapons.byId(id);
            names.add(weapon == null ? id : weapon.displayName());
        }

        String base = path(uuid);
        data.set(base + ".granted", season());
        data.set(base + ".season", season());
        data.set(base + ".name", player.getName());
        save();

        if (items.isEmpty()) return;

        List<ItemStack> boxes = shulkersFor(items);
        Map<Integer, ItemStack> leftover = player.getEnderChest().addItem(boxes.toArray(new ItemStack[0]));
        boolean inEnderChest = leftover.isEmpty();
        if (!inEnderChest) WeaponRewards.give(player, new ArrayList<>(leftover.values()));

        player.sendMessage(Component.text("Season " + season() + " has started. Your limited weapons came with you: "
                + String.join(", ", names) + ". "
                + (inEnderChest ? "They are in " + (boxes.size() == 1 ? "a shulker box" : boxes.size() + " shulker boxes")
                + " in your ender chest." : "Your ender chest was full, so the shulker box(es) were given to you directly."),
                NamedTextColor.GOLD));
    }

    private List<ItemStack> shulkersFor(List<ItemStack> items) {
        int perBox = 27;
        int boxCount = (items.size() + perBox - 1) / perBox;
        List<ItemStack> boxes = new ArrayList<>();
        for (int i = 0; i < boxCount; i++) {
            ItemStack box = new ItemStack(Material.PURPLE_SHULKER_BOX);
            BlockStateMeta meta = (BlockStateMeta) box.getItemMeta();
            ShulkerBox state = (ShulkerBox) meta.getBlockState();
            for (ItemStack item : items.subList(i * perBox, Math.min(items.size(), (i + 1) * perBox))) {
                state.getInventory().addItem(item);
            }
            meta.setBlockState(state);
            String title = "Season " + (season() - 1) + " limiteds" + (boxCount > 1 ? " (" + (i + 1) + "/" + boxCount + ")" : "");
            meta.displayName(Component.text(title, NamedTextColor.LIGHT_PURPLE).decoration(TextDecoration.ITALIC, false));
            box.setItemMeta(meta);
            boxes.add(box);
        }
        return boxes;
    }

    private Set<String> carriedBy(Player player) {
        Set<String> found = new LinkedHashSet<>();
        scan(player.getInventory(), found);
        scan(player.getEnderChest(), found);
        ItemStack cursor = player.getItemOnCursor();
        String onCursor = idOf(cursor);
        if (onCursor != null) found.add(onCursor);
        return found;
    }

    private void scan(Inventory inventory, Set<String> found) {
        for (ItemStack stack : inventory.getContents()) {
            String id = idOf(stack);
            if (id != null) {
                found.add(id);
            } else if (stack != null && stack.hasItemMeta() && stack.getItemMeta() instanceof BlockStateMeta box
                    && box.getBlockState() instanceof ShulkerBox shulker) {
                scan(shulker.getInventory(), found);
            }
        }
    }

    private String idOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        for (CustomWeapon weapon : weapons.all()) {
            if (weapon.limited() && weapon.isWeapon(stack)) return weapon.id();
        }
        return null;
    }

    private static String path(UUID uuid) {
        return "players." + uuid;
    }
}
