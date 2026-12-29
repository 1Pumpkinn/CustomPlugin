package net.rose.customplugin.feature.season;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponManager;
import net.rose.customplugin.api.registry.WeaponRegistry;
import net.rose.customplugin.feature.team.TeamManager;
import net.rose.customplugin.util.WeaponRewards;
import net.rose.customplugin.util.WorldFiles;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.ShulkerBox;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Keeps the limited weapons (the advent calendar and other seasonal weapons, see {@link CustomWeapon#isLimited()}) of
 * every player across a season reset.
 *
 * <p>Players are only read when an admin runs {@code /season save}: inventory, armor, offhand and ender chest,
 * shulker boxes and bundles included, plus team vaults, online players live and offline players from their saved player
 * file ({@code playerdata/<uuid>.dat}). A snapshot replaces each player's list with what it finds, so lost weapons
 * drop off. Joining and leaving never change the list.
 * {@code /season new <number>} moves the server to the next season, and each player with weapons on the list gets
 * them back once, a moment after they join, in a shulker box in their ender chest.
 *
 * <p>The file looks like this:
 * <pre>
 * season: 2
 * players:
 *   &lt;uuid&gt;:
 *     name: Tyrone
 *     season: 1        (the season the weapons were recorded in; only an older season than the current one is handed back)
 *     extra: {}        (weapons added by hand with /season addweapon, with how many)
 *     granted: 2       (the last season the weapons were handed back for)
 *     weapons: {santahat: 1, peppermintcutlass: 5}
 * </pre>
 */
public final class SeasonCarryover implements Listener {

    private static final long GRANT_DELAY_TICKS = 40L;

    private final JavaPlugin plugin;
    private final WeaponManager weapons;
    private final WeaponRegistry registry;
    private final File file;
    private final TeamManager teams;
    private final YamlConfiguration data;
    private Consumer<Player> seasonStartListener;

    public SeasonCarryover(JavaPlugin plugin, WeaponManager weapons, WeaponRegistry registry, TeamManager teams) {
        this.teams = teams;
        this.plugin = plugin;
        this.weapons = weapons;
        this.registry = registry;
        this.file = new File(plugin.getDataFolder(), "season-carryover.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    /** Called for every online player when a new season starts. */
    public void onSeasonStart(Consumer<Player> listener) {
        this.seasonStartListener = listener;
    }

    public int season() {
        return Math.max(1, data.getInt("season", 1));
    }

    /** The ids of every weapon that is carried over, in registration order. */
    public List<String> carriedIds() {
        List<String> ids = new ArrayList<>();
        for (CustomWeapon weapon : weapons.all()) {
            if (weapon.isCarriedOver()) ids.add(weapon.id());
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

    /** Everything that will come back for the player, with how many of each: what they were seen carrying plus what an admin added by hand. */
    public Map<String, Integer> weaponsOf(UUID uuid) {
        Map<String, Integer> all = seenOf(uuid);
        for (Map.Entry<String, Integer> extra : extraOf(uuid).entrySet()) {
            all.merge(extra.getKey(), extra.getValue(), Integer::sum);
        }
        all.keySet().removeIf(id -> !isCarried(id));
        return all;
    }

    private Map<String, Integer> seenOf(UUID uuid) {
        return countsAt(path(uuid) + ".weapons");
    }

    private Map<String, Integer> extraOf(UUID uuid) {
        return countsAt(path(uuid) + ".extra");
    }

    private Map<String, Integer> countsAt(String at) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        ConfigurationSection section = data.getConfigurationSection(at);
        if (section == null) return counts;
        for (String id : section.getKeys(false)) {
            int amount = section.getInt(id);
            if (amount > 0) counts.put(id, amount);
        }
        return counts;
    }

    private void setCounts(String at, Map<String, Integer> counts) {
        data.set(at, null);
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (entry.getValue() > 0) data.set(at + "." + entry.getKey(), entry.getValue());
        }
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

    /**
     * Writes down the limited weapons of every player: the online ones from what they carry right now, everyone else
     * from their saved player file. Only ever adds to the lists. The result goes to {@code done} on the main thread.
     */
    public void snapshotAll(Consumer<Snapshot> done) {
        Set<UUID> live = new HashSet<>();
        for (Player online : Bukkit.getOnlinePlayers()) live.add(online.getUniqueId());

        List<File> files = playerDataFiles(live);
        List<PlayerDataScanner.Probe> probes = probes();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            Map<UUID, Map<String, Integer>> results = new LinkedHashMap<>();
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
                // Online players and vaults are read in the same tick, so a weapon can't be moved in between.
                Map<UUID, String> names = new LinkedHashMap<>();
                Map<UUID, Map<String, Integer>> found = new LinkedHashMap<>(results);
                int online = 0;
                for (Player player : Bukkit.getOnlinePlayers()) {
                    found.put(player.getUniqueId(), carriedBy(player));
                    names.put(player.getUniqueId(), player.getName());
                    online++;
                }
                int changes = applyAll(found, names);
                save();
                done.accept(new Snapshot(online, results.size(), changes, unreadable));
            });
        });
    }

    private int applyAll(Map<UUID, Map<String, Integer>> found, Map<UUID, String> names) {
        // Someone still waiting for their weapons keeps their list as it is.
        found.keySet().removeIf(this::isDue);
        Map<UUID, Map<String, Integer>> previous = new LinkedHashMap<>();
        for (UUID uuid : recordedUuids()) {
            Map<String, Integer> seen = seenOf(uuid);
            seen.keySet().removeIf(id -> !isCarried(id));
            previous.put(uuid, seen);
        }

        Map<UUID, Map<String, Integer>> shares = new LinkedHashMap<>();
        for (TeamManager.VaultContents team : teams.vaultContents()) {
            Map<String, Integer> vault = countsOf(team.items());
            Map<String, Integer> reserved = new LinkedHashMap<>();
            for (UUID member : team.members()) {
                if (found.containsKey(member)) continue;
                countsAt(path(member) + ".vault").forEach((id, amount) -> reserved.merge(id, amount, Integer::sum));
            }
            shares.putAll(SnapshotRules.shares(vault, team.members(), found, previous, reserved));
        }

        int changes = 0;
        for (Map.Entry<UUID, Map<String, Integer>> entry : found.entrySet()) {
            UUID uuid = entry.getKey();
            Map<String, Integer> share = shares.getOrDefault(uuid, Map.of());
            Map<String, Integer> has = new LinkedHashMap<>(entry.getValue());
            share.forEach((id, amount) -> has.merge(id, amount, Integer::sum));
            Map<String, Integer> before = previous.getOrDefault(uuid, Map.of());
            if (has.isEmpty() && before.isEmpty()) continue;

            String base = path(uuid);
            if (!has.equals(before)) changes++;
            setCounts(base + ".weapons", has);
            setCounts(base + ".vault", share);
            String shown = names.containsKey(uuid) ? names.get(uuid) : Bukkit.getOfflinePlayer(uuid).getName();
            if (shown != null) data.set(base + ".name", shown);
            if (!data.contains(base + ".season")) data.set(base + ".season", season());
        }
        return changes;
    }

    private Map<String, Integer> countsOf(List<ItemStack> items) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (ItemStack item : items) scanStack(item, counts, 1);
        return counts;
    }

    private List<PlayerDataScanner.Probe> probes() {
        List<PlayerDataScanner.Probe> probes = new ArrayList<>();
        for (CustomWeapon weapon : weapons.all()) {
            if (!weapon.isCarriedOver()) continue;
            probes.add(new PlayerDataScanner.Probe(weapon.id(), weapon.baseMaterial().getKey().toString(), weapon.key().toString()));
        }
        return probes;
    }

    private List<File> playerDataFiles(Set<UUID> skip) {
        List<File> files = new ArrayList<>();
        if (Bukkit.getWorlds().isEmpty()) return files;
        File world = WorldFiles.root(Bukkit.getWorlds().get(0).getWorldFolder());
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

    /** Adds copies of a weapon to a player's list by hand. They stay until removed by hand. Returns how many the player has by hand now. */
    public int addManual(UUID uuid, String name, String id, int amount) {
        id = id.toLowerCase(Locale.ROOT);
        String base = path(uuid);
        Map<String, Integer> extra = extraOf(uuid);
        extra.merge(id, Math.max(1, amount), Integer::sum);
        setCounts(base + ".extra", extra);
        if (name != null) data.set(base + ".name", name);
        if (!data.contains(base + ".season")) data.set(base + ".season", season());
        save();
        return extra.get(id);
    }

    /**
     * Takes copies of a weapon off a player's list, the ones added by hand first. An amount of 0 or less takes them all
     * off. Returns how many were taken off.
     */
    public int remove(UUID uuid, String id, int amount) {
        id = id.toLowerCase(Locale.ROOT);
        String base = path(uuid);
        Map<String, Integer> extra = extraOf(uuid);
        Map<String, Integer> seen = seenOf(uuid);
        int have = extra.getOrDefault(id, 0) + seen.getOrDefault(id, 0);
        int toRemove = amount <= 0 ? have : Math.min(amount, have);
        if (toRemove == 0) return 0;

        int fromExtra = Math.min(toRemove, extra.getOrDefault(id, 0));
        extra.merge(id, -fromExtra, Integer::sum);
        seen.merge(id, -(toRemove - fromExtra), Integer::sum);
        setCounts(base + ".extra", extra);
        setCounts(base + ".weapons", seen);
        save();
        return toRemove;
    }

    /**
     * Moves to the next season (the list is backed up first) and hands the weapons back to everyone online. Returns null when it worked, otherwise why it did not.
     */
    public String start(int number) {
        if (number <= season()) return "The new season has to be above the current one (" + season() + ").";
        try {
            Files.copy(file.toPath(), new File(plugin.getDataFolder(), "season-carryover-season" + season() + "-backup.yml").toPath(),
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not back up season-carryover.yml: " + e.getMessage());
        }
        data.set("season", number);
        data.set("locked", null);
        save();
        for (Player online : Bukkit.getOnlinePlayers()) {
            grantLater(online);
            if (seasonStartListener != null) seasonStartListener.accept(online);
        }
        return null;
    }

    /**
     * Puts the player down as a Season 1 rank owner. Kept in this file, so it outlives the player data wipe. The keys are still called {@code og} so existing owners are not lost.
     */
    public void recordSeason1(UUID uuid, String name) {
        data.set(path(uuid) + ".og", true);
        data.set(path(uuid) + ".name", name);
        save();
    }

    /** Whether the player owns the Season 1 rank and has not been handed it yet this season. */
    public boolean isSeason1Due(UUID uuid) {
        return data.getBoolean(path(uuid) + ".og") && data.getInt(path(uuid) + ".og-granted", 0) < season();
    }

    public void markSeason1Granted(UUID uuid) {
        data.set(path(uuid) + ".og-granted", season());
        save();
    }

    public List<UUID> season1Owners() {
        List<UUID> owners = new ArrayList<>();
        ConfigurationSection players = data.getConfigurationSection("players");
        if (players == null) return owners;
        for (String key : players.getKeys(false)) {
            if (players.getBoolean(key + ".og")) owners.add(UUID.fromString(key));
        }
        return owners;
    }

    public boolean isSeason1Renamed() {
        return data.getBoolean("season1-renamed", false);
    }

    public void markSeason1Renamed() {
        data.set("season1-renamed", true);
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
    }

    private void grantLater(Player player) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) grant(player);
        }, GRANT_DELAY_TICKS);
    }

    private void grant(Player player) {
        UUID uuid = player.getUniqueId();
        if (!isDue(uuid)) return;

        Map<String, Integer> alreadyCarried = carriedBy(player);
        List<ItemStack> items = new ArrayList<>();
        List<String> names = new ArrayList<>();
        // Team vaults survive a wipe: don't hand out a second copy of what is still in there.
        Map<String, Integer> inVault = new LinkedHashMap<>();
        for (TeamManager.VaultContents team : teams.vaultContents()) {
            if (team.members().contains(uuid)) inVault = countsOf(team.items());
        }
        Map<String, Integer> counted = countsAt(path(uuid) + ".vault");
        for (Map.Entry<String, Integer> owned : weaponsOf(uuid).entrySet()) {
            String id = owned.getKey();
            int missing = owned.getValue() - alreadyCarried.getOrDefault(id, 0)
                    - Math.min(counted.getOrDefault(id, 0), inVault.getOrDefault(id, 0));
            int given = 0;
            for (int i = 0; i < missing; i++) {
                ItemStack item = registry.create(id);
                if (item == null) break;
                items.add(item);
                given++;
            }
            if (given == 0) continue;
            CustomWeapon weapon = weapons.byId(id);
            String display = weapon == null ? id : weapon.displayName();
            names.add(given > 1 ? display + " x" + given : display);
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

    private Map<String, Integer> carriedBy(Player player) {
        Map<String, Integer> found = new LinkedHashMap<>();
        scan(player.getInventory(), found, 1);
        scan(player.getEnderChest(), found, 1);
        scanStack(player.getItemOnCursor(), found, 1);
        return found;
    }

    private void scan(Inventory inventory, Map<String, Integer> found, int multiplier) {
        for (ItemStack stack : inventory.getContents()) scanStack(stack, found, multiplier);
    }

    private void scanStack(ItemStack stack, Map<String, Integer> found, int multiplier) {
        if (stack == null || stack.isEmpty()) return;
        String id = idOf(stack);
        if (id != null) {
            found.merge(id, stack.getAmount() * multiplier, Integer::sum);
            return;
        }
        if (!stack.hasItemMeta()) return;
        int inside = stack.getAmount() * multiplier;
        if (stack.getItemMeta() instanceof BlockStateMeta box && box.getBlockState() instanceof ShulkerBox shulker) {
            scan(shulker.getInventory(), found, inside);
        } else if (stack.getItemMeta() instanceof BundleMeta bundle) {
            for (ItemStack inBundle : bundle.getItems()) scanStack(inBundle, found, inside);
        }
    }

    private String idOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        for (CustomWeapon weapon : weapons.all()) {
            if (weapon.isCarriedOver() && weapon.isWeapon(stack)) return weapon.id();
        }
        return null;
    }

    private static String path(UUID uuid) {
        return "players." + uuid;
    }
}
