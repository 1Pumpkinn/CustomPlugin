package net.rose.customplugin.feature.team;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.util.AsyncFiles;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * All teams, one file each in teams/. Teammates can't hurt each other with weapon abilities or passives: every
 * ability asks {@link net.rose.customplugin.api.target.Targets}, and true damage asks again. Normal melee and arrow
 * hits are handled by {@link TeamListener} and the team's /team pvp setting.
 *
 * <p>The static methods exist because the target checks are static.
 */
public final class TeamManager {

    /** Marks an inventory as a team vault. */
    public static final class Vault implements InventoryHolder {
        final Team team;
        private Inventory inventory;

        private Vault(Team team) {
            this.team = team;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static TeamManager instance;

    private final JavaPlugin plugin;
    private final File folder;
    private final File waitsFile;
    private final Map<UUID, Team> teams = new HashMap<>();
    /** Concurrent because the async chat thread reads it. */
    private final Map<UUID, Team> byMember = new ConcurrentHashMap<>();
    /** Pair key -> when the two stopped being teammates (millis). Used for the bounty wait. */
    private final Map<String, Long> partedAt = new HashMap<>();
    /** Teams changed since the last save. */
    private final Set<Team> dirty = new HashSet<>();

    public TeamManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.folder = new File(plugin.getDataFolder(), "teams");
        this.waitsFile = new File(plugin.getDataFolder(), "team-waits.yml");
        load();
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::saveDirty, 100L, 100L);
    }

    public static void init(TeamManager manager) {
        instance = manager;
    }

    /** Closes open vaults and saves. Call before {@link AsyncFiles#shutdown()}. */
    public static void shutdown() {
        if (instance == null) return;
        // The close listener no longer runs while the plugin is disabling, so save every team here.
        for (Team team : instance.teams.values()) {
            instance.closeVaults(team, null);
            instance.saveNow(team);
        }
        instance = null;
    }

    /** Whether the two entities are players on the same team. */
    public static boolean protects(Entity caster, Entity victim) {
        return instance != null
                && caster instanceof Player a
                && victim instanceof Player b
                && instance.teammates(a.getUniqueId(), b.getUniqueId());
    }

    /**
     * Millis until the two may claim each other's bounty after they stopped being teammates, 0 if there is no wait.
     * This stops someone leaving the team right before a kill to collect the bounty.
     */
    public static long bountyWaitRemaining(Entity a, Entity b) {
        if (instance == null || !(a instanceof Player pa) || !(b instanceof Player pb)) return 0;
        Long since = instance.partedAt.get(pairKey(pa.getUniqueId(), pb.getUniqueId()));
        if (since == null) return 0;
        return Math.max(0, since + instance.waitMillis() - System.currentTimeMillis());
    }

    public Team teamOf(UUID player) {
        return byMember.get(player);
    }

    public Team byId(UUID id) {
        return teams.get(id);
    }

    public Team byName(String name) {
        for (Team team : teams.values()) {
            if (team.name.equalsIgnoreCase(name)) return team;
        }
        return null;
    }

    public boolean teammates(UUID a, UUID b) {
        if (a.equals(b)) return false;
        Team team = byMember.get(a);
        return team != null && team == byMember.get(b);
    }

    Team create(String name, UUID owner) {
        Team team = new Team(UUID.randomUUID(), name);
        team.members.put(owner, Team.Role.OWNER);
        teams.put(team.id, team);
        byMember.put(owner, team);
        saveNow(team);
        return team;
    }

    /** Vault titles are fixed when an inventory is made, so each vault is remade with its contents. */
    void rename(Team team, String name) {
        closeVaults(team, null);
        team.name = name;
        team.vaults.replaceAll((number, old) -> {
            Inventory vault = createVault(team, number, old.getSize() - 1);
            vault.setContents(old.getContents());
            return vault;
        });
        saveNow(team);
    }

    void addMember(Team team, UUID player) {
        for (UUID other : team.members.keySet()) partedAt.remove(pairKey(player, other));
        team.members.put(player, Team.Role.MEMBER);
        byMember.put(player, team);
        saveWaits();
        saveNow(team);
    }

    void removeMember(Team team, UUID player) {
        team.members.remove(player);
        byMember.remove(player);
        long now = System.currentTimeMillis();
        for (UUID other : team.members.keySet()) partedAt.put(pairKey(player, other), now);
        closeVaults(team, player);
        saveWaits();
        saveNow(team);
    }

    /** The caller checks that the vaults are empty first, so nothing is lost. */
    void disband(Team team) {
        for (UUID member : new ArrayList<>(team.members.keySet())) removeMember(team, member);
        teams.remove(team.id);
        dirty.remove(team);
        AsyncFiles.delete(plugin, fileOf(team));
    }

    public void broadcast(Team team, Component message) {
        for (UUID member : team.members.keySet()) {
            Player online = Bukkit.getPlayer(member);
            if (online != null) online.sendMessage(message);
        }
    }

    // ----- upgrades -----

    public int slots(Team team) {
        return Math.max(1, plugin.getConfig().getInt("teams.base-slots", 4))
                + team.slotLevel * Math.max(1, plugin.getConfig().getInt("teams.slots-per-upgrade", 1));
    }

    /** Price of the next level in Kill Tokens, or -1 when there is no next level. */
    int nextCost(String path, int level) {
        List<Integer> costs = plugin.getConfig().getIntegerList(path);
        return level < costs.size() ? Math.max(0, costs.get(level)) : -1;
    }

    // ----- vaults -----

    /** The inventory of vault {@code number} (1 to the team's vault level). */
    Inventory vault(Team team, int number) {
        return team.vaults.computeIfAbsent(number, n -> createVault(team, n, 0));
    }

    private Inventory createVault(Team team, int number, int highestSlot) {
        int rows = Math.clamp(plugin.getConfig().getInt("teams.vault-rows", 3), 1, 6);
        rows = Math.max(rows, highestSlot / 9 + 1); // fewer rows in the config never hides stored items
        Vault holder = new Vault(team);
        holder.inventory = Bukkit.createInventory(holder, rows * 9,
                Component.text(team.name + " vault " + number, NamedTextColor.DARK_GRAY));
        return holder.inventory;
    }

    boolean vaultsEmpty(Team team) {
        return team.vaults.values().stream().allMatch(Inventory::isEmpty);
    }

    /** Closes the team's vaults for one player, or for everyone when {@code player} is null. */
    private void closeVaults(Team team, UUID player) {
        for (Inventory vault : team.vaults.values()) {
            for (HumanEntity viewer : new ArrayList<>(vault.getViewers())) {
                if (player == null || viewer.getUniqueId().equals(player)) viewer.closeInventory();
            }
        }
    }

    /** Removes matching items from every vault (/removeweapon ... all). Returns how many were removed. */
    public int removeFromVaults(Predicate<ItemStack> matcher) {
        int removed = 0;
        for (Team team : teams.values()) {
            for (Inventory vault : team.vaults.values()) {
                ItemStack[] contents = vault.getContents();
                for (int slot = 0; slot < contents.length; slot++) {
                    ItemStack stack = contents[slot];
                    if (stack == null || !matcher.test(stack)) continue;
                    removed += stack.getAmount();
                    vault.setItem(slot, null);
                    dirty.add(team);
                }
            }
        }
        saveDirty();
        return removed;
    }

    /** Every team's members (the owner first) with what is in its vaults right now. */
    public List<VaultContents> vaultContents() {
        List<VaultContents> result = new ArrayList<>();
        for (Team team : teams.values()) {
            List<UUID> members = new ArrayList<>(team.members.keySet());
            members.sort(java.util.Comparator.comparing(member -> team.members.get(member) != Team.Role.OWNER));
            List<ItemStack> items = new ArrayList<>();
            for (Inventory vault : team.vaults.values()) {
                for (ItemStack stack : vault.getContents()) {
                    if (stack != null) items.add(stack);
                }
            }
            result.add(new VaultContents(members, items));
        }
        return result;
    }

    public record VaultContents(List<UUID> members, List<ItemStack> items) {
    }

    // ----- saving -----

    /** Saves within a few seconds (used for vault clicks). */
    void markDirty(Team team) {
        if (teams.containsKey(team.id)) dirty.add(team);
    }

    void saveNow(Team team) {
        if (!teams.containsKey(team.id)) return;
        dirty.remove(team);
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("name", team.name);
        team.members.forEach((id, role) -> yaml.set("members." + id, role.name()));
        yaml.set("slot-level", team.slotLevel);
        yaml.set("vault-level", team.vaultLevel);
        yaml.set("friendly-fire", team.friendlyFire);
        saveSpot(yaml, "home", team.home);
        saveSpot(yaml, "warp", team.warp);
        team.vaults.forEach((number, vault) -> {
            for (int slot = 0; slot < vault.getSize(); slot++) {
                ItemStack stack = vault.getItem(slot);
                if (stack != null && !stack.isEmpty()) yaml.set("vaults." + number + "." + slot, stack);
            }
        });
        AsyncFiles.write(plugin, fileOf(team), yaml.saveToString());
    }

    private void saveDirty() {
        for (Team team : new ArrayList<>(dirty)) saveNow(team);
    }

    private File fileOf(Team team) {
        return new File(folder, team.id + ".yml");
    }

    private static void saveSpot(YamlConfiguration yaml, String path, Team.Spot spot) {
        if (spot == null) return;
        yaml.set(path + ".world", spot.world());
        yaml.set(path + ".x", spot.x());
        yaml.set(path + ".y", spot.y());
        yaml.set(path + ".z", spot.z());
        yaml.set(path + ".yaw", (double) spot.yaw());
        yaml.set(path + ".pitch", (double) spot.pitch());
    }

    private static Team.Spot loadSpot(YamlConfiguration yaml, String path) {
        String world = yaml.getString(path + ".world");
        if (world == null) return null;
        return new Team.Spot(world, yaml.getDouble(path + ".x"), yaml.getDouble(path + ".y"), yaml.getDouble(path + ".z"),
                (float) yaml.getDouble(path + ".yaw"), (float) yaml.getDouble(path + ".pitch"));
    }

    private void load() {
        File[] files = folder.listFiles((dir, name) -> name.endsWith(".yml"));
        if (files != null) {
            for (File file : files) {
                try {
                    loadTeam(file);
                } catch (IOException | InvalidConfigurationException | RuntimeException e) {
                    // Not loaded means never saved over, so the file can still be repaired by hand.
                    plugin.getLogger().severe("Could not load team file " + file.getName() + ": " + e);
                }
            }
        }
        YamlConfiguration waits = YamlConfiguration.loadConfiguration(waitsFile);
        for (String key : waits.getKeys(false)) partedAt.put(key, waits.getLong(key));
    }

    private void loadTeam(File file) throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(file);
        String id = file.getName().substring(0, file.getName().length() - ".yml".length());
        String name = yaml.getString("name");
        ConfigurationSection members = yaml.getConfigurationSection("members");
        if (name == null || members == null) throw new InvalidConfigurationException("no name or members");

        Team team = new Team(UUID.fromString(id), name);
        for (String key : members.getKeys(false)) {
            team.members.put(UUID.fromString(key), Team.Role.valueOf(members.getString(key, "MEMBER").toUpperCase(Locale.ROOT)));
        }
        team.slotLevel = yaml.getInt("slot-level");
        team.vaultLevel = yaml.getInt("vault-level");
        team.friendlyFire = yaml.getBoolean("friendly-fire");
        team.home = loadSpot(yaml, "home");
        team.warp = loadSpot(yaml, "warp");

        ConfigurationSection vaults = yaml.getConfigurationSection("vaults");
        if (vaults != null) {
            for (String number : vaults.getKeys(false)) {
                ConfigurationSection slots = vaults.getConfigurationSection(number);
                if (slots == null) continue;
                int highest = slots.getKeys(false).stream().mapToInt(Integer::parseInt).max().orElse(0);
                Inventory vault = createVault(team, Integer.parseInt(number), highest);
                for (String slot : slots.getKeys(false)) {
                    ItemStack stack = slots.getItemStack(slot);
                    if (stack == null) throw new InvalidConfigurationException("unreadable item in vault " + number);
                    vault.setItem(Integer.parseInt(slot), stack);
                }
                team.vaults.put(Integer.parseInt(number), vault);
            }
        }
        teams.put(team.id, team);
        team.members.keySet().forEach(member -> byMember.put(member, team));
    }

    private long waitMillis() {
        return Math.max(0, plugin.getConfig().getInt("bounty.untrust-wait-days", 3)) * 86_400_000L;
    }

    private void saveWaits() {
        long over = System.currentTimeMillis() - waitMillis();
        partedAt.values().removeIf(since -> since <= over);
        YamlConfiguration yaml = new YamlConfiguration();
        partedAt.forEach(yaml::set);
        AsyncFiles.write(plugin, waitsFile, yaml.saveToString());
    }

    private static String pairKey(UUID a, UUID b) {
        String x = a.toString();
        String y = b.toString();
        return x.compareTo(y) < 0 ? x + "_" + y : y + "_" + x;
    }
}
