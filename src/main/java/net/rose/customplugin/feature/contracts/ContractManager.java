package net.rose.customplugin.feature.contracts;

import net.rose.customplugin.feature.crate.CrateClaims;
import net.rose.customplugin.util.AsyncFiles;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.util.WeaponRewards;
import net.rose.customplugin.weapon.killtoken.KillToken;
import net.rose.customplugin.weapon.turtlearmor.TurtleArmor;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.Statistic;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The daily contracts: every player gets a few random contracts a day ({@code contracts.per-day}, 3 by default), works
 * towards them just by playing, and claims a reward for each finished one from the contracts menu
 * ({@link ContractMenu}, opened by the Contracts NPC through /contracts). The day changes at midnight in
 * {@code contracts.timezone}; contracts that were not finished are gone and a fresh set is dealt.
 *
 * <p>Progress is counted by {@link ContractListener}. What a player has is saved in {@code contract-data.yml} in the
 * plugin folder, written every 30 seconds, when a player leaves, when a reward is claimed and when the plugin stops.
 */
public final class ContractManager {

    /** One contract a player was dealt today. */
    public static final class Active {
        private final ContractType type;
        private double progress;
        private boolean claimed;
        private long base; // the walked distance (in cm) when the contract was dealt, for the steps contract

        private Active(ContractType type) {
            this.type = type;
        }

        public ContractType type() {
            return type;
        }

        public double progress() {
            return progress;
        }

        public boolean claimed() {
            return claimed;
        }
    }

    /** What a player has today. */
    public static final class Daily {
        private LocalDate day;
        private int streak;
        private final List<Active> contracts = new ArrayList<>();

        /** The contracts, in the order they are shown. */
        public List<Active> contracts() {
            return Collections.unmodifiableList(contracts);
        }

        public int streak() {
            return streak;
        }
    }

    public enum ClaimResult {
        OK, OK_WAITING, NOT_DONE, ALREADY_CLAIMED, NO_REWARD, INVALID
    }

    public static final int MAX_PER_DAY = 5;
    private static final long FLUSH_TICKS = 20L * 30;
    private static final long TRACK_TICKS = 40L;
    private static final long KEEP_DAYS = 30;
    private static final String SETTINGS_FILE = "contracts.yml";
    private static final String DATA_FILE = "contract-data.yml";
    private static final int DEFAULTS_VERSION = 2;

    /** Setting under contracts.list -> the old default and the one that replaces it. */
    private static final Map<String, Object[]> UPGRADES = Map.ofEntries(
            Map.entry("deal_damage.target", new Object[]{1000, 600}),
            Map.entry("take_damage.target", new Object[]{10000, 5000}),
            Map.entry("steps.target", new Object[]{10000, 6000}),
            Map.entry("pop_totems.target", new Object[]{100, 50}),
            Map.entry("break_blocks.target", new Object[]{1000, 600}),
            Map.entry("fish.target", new Object[]{100, 50}),
            Map.entry("bow_shots.target", new Object[]{100, 60}),
            Map.entry("break_shields.target", new Object[]{100, 50}),
            Map.entry("pop_totems.reward", new Object[]{"weapon:soultotem",
                    "weapon:soultotem,mimic,metalicmace,gravestonemace,bloodthirstscythe"}),
            Map.entry("break_blocks.reward", new Object[]{"weapon:molerminer",
                    "weapon:molerminer,axeblade,titanaxe,volcanicaxe"}),
            Map.entry("fish.reward", new Object[]{"weapon:enderrod",
                    "weapon:enderrod,tideblade"}),
            Map.entry("turtle_armor.reward", new Object[]{"weapon:turtlechestplate",
                    "weapon:turtlehelmet,turtlechestplate,turtleleggings,turtleboots"}),
            Map.entry("bow_shots.reward", new Object[]{"weapon:huntersbow",
                    "weapon:huntersbow,tricksterbow,queenbeecrossbow"}),
            Map.entry("break_shields.reward", new Object[]{"weapon:skullbash",
                    "weapon:skullbash,unoreverseshield,titanaxe"}));

    private final JavaPlugin plugin;
    private final WeaponRewards rewards;
    private final KillToken killToken;
    private final TurtleArmor turtleArmor;
    private final File file;
    /** Rewards that did not fit in the inventory, waiting to be collected from the contracts menu. */
    private final CrateClaims waiting;
    private final YamlConfiguration data;
    private final Map<UUID, Daily> cache = new HashMap<>();
    private volatile boolean dirty;
    private Component lastClaimed = Component.empty();
    private BukkitTask flushTask;
    private BukkitTask trackTask;

    public ContractManager(JavaPlugin plugin, WeaponRewards rewards, KillToken killToken, TurtleArmor turtleArmor) {
        this.plugin = plugin;
        this.rewards = rewards;
        this.killToken = killToken;
        this.turtleArmor = turtleArmor;
        this.waiting = new CrateClaims(plugin, "contract-claims.yml");
        upgradeFiles();
        this.file = new File(plugin.getDataFolder(), DATA_FILE);
        this.data = YamlConfiguration.loadConfiguration(file);
        prune();
    }

    /**
     * Player progress used to share contracts.yml with the settings, so each could overwrite the other: it now has its
     * own file. Settings still on an old default are moved to the new one once; changed values are left alone.
     */
    private void upgradeFiles() {
        File settingsFile = new File(plugin.getDataFolder(), SETTINGS_FILE);
        if (!settingsFile.exists()) return;
        YamlConfiguration settings = new YamlConfiguration();
        try {
            settings.load(settingsFile);
        } catch (IOException | InvalidConfigurationException e) {
            plugin.getLogger().severe("Could not read contracts.yml, leaving it as it is: " + e.getMessage());
            return;
        }

        boolean changed = false;
        boolean movedPlayers = false;
        ConfigurationSection players = settings.getConfigurationSection("players");
        if (players != null) {
            File dataFile = new File(plugin.getDataFolder(), DATA_FILE);
            if (!dataFile.exists()) {
                YamlConfiguration moved = new YamlConfiguration();
                for (String path : players.getKeys(true)) {
                    if (!players.isConfigurationSection(path)) moved.set("players." + path, players.get(path));
                }
                try {
                    moved.save(dataFile);
                } catch (IOException e) {
                    plugin.getLogger().severe("Could not move contract progress to " + DATA_FILE + ": " + e.getMessage());
                    return;
                }
            }
            settings.set("players", null);
            changed = true;
            movedPlayers = true;
        }

        if (settings.getInt("contracts.defaults-version", 1) < DEFAULTS_VERSION) {
            for (Map.Entry<String, Object[]> upgrade : UPGRADES.entrySet()) {
                String path = "contracts.list." + upgrade.getKey();
                Object current = settings.get(path);
                if (current != null && current.toString().equals(upgrade.getValue()[0].toString())) {
                    settings.set(path, upgrade.getValue()[1]);
                }
            }
            settings.set("contracts.defaults-version", DEFAULTS_VERSION);
            changed = true;
        }
        if (!changed) return;

        try {
            settings.save(settingsFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not update contracts.yml: " + e.getMessage());
            return;
        }
        plugin.reloadConfig();
        if (movedPlayers) {
            plugin.getConfig().set("players", null); // an older save may have copied it into config.yml too
            plugin.saveConfig();
        }
    }

    /** Starts the saving and the polling of the contracts that are checked on a timer (steps, turtle armor). */
    public void start() {
        this.flushTask = Bukkit.getScheduler().runTaskTimer(plugin, this::flush, FLUSH_TICKS, FLUSH_TICKS);
        this.trackTask = Bukkit.getScheduler().runTaskTimer(plugin, this::pollOnline, TRACK_TICKS, TRACK_TICKS);
    }

    public void shutdown() {
        if (flushTask != null) flushTask.cancel();
        if (trackTask != null) trackTask.cancel();
        for (Map.Entry<UUID, Daily> entry : cache.entrySet()) write(entry.getKey(), entry.getValue());
        dirty = true;
        flush();
        cache.clear();
    }

    public ZoneId zone() {
        String name = plugin.getConfig().getString("contracts.timezone", plugin.getConfig().getString("advent.timezone", "America/Toronto"));
        try {
            return ZoneId.of(name);
        } catch (DateTimeException e) {
            return ZoneId.of("America/Toronto");
        }
    }

    public LocalDate today() {
        return LocalDate.now(zone());
    }

    /** Seconds until the next set of contracts is dealt (midnight in the contracts time zone). */
    public long secondsUntilReset() {
        ZonedDateTime now = ZonedDateTime.now(zone());
        ZonedDateTime next = now.toLocalDate().plusDays(1).atStartOfDay(zone());
        return Math.max(0, Duration.between(now, next).getSeconds());
    }

    public int target(ContractType type) {
        return Math.max(1, plugin.getConfig().getInt("contracts.list." + type.id() + ".target", type.defaultTarget()));
    }

    public String rewardSpec(ContractType type) {
        return plugin.getConfig().getString("contracts.list." + type.id() + ".reward", type.defaultReward());
    }

    private boolean enabled(ContractType type) {
        return plugin.getConfig().getBoolean("contracts.list." + type.id() + ".enabled", true);
    }

    /** The description of a contract with its target filled in ("Deal 1,000 damage to players"). */
    public String describe(ContractType type) {
        return type.descriptionTemplate().replace("{target}", String.format(Locale.US, "%,d", target(type)));
    }

    public boolean isDone(Active active) {
        return active.progress >= target(active.type);
    }

    /** Today's contracts for the player, dealt now if they have none yet today. */
    public Daily daily(Player player) {
        UUID id = player.getUniqueId();
        Daily daily = cache.get(id);
        if (daily == null) daily = load(id);

        LocalDate today = today();
        if (daily == null || !today.equals(daily.day)) {
            int streak = daily == null ? 0 : daily.streak;
            daily = new Daily();
            daily.day = today;
            daily.streak = streak; // a kill streak carries over midnight, only dying ends it
            assign(player, daily);
            dirty = true;
        }
        cache.put(id, daily);
        return daily;
    }

    private void assign(Player player, Daily daily) {
        daily.contracts.clear();
        List<ContractType> pool = new ArrayList<>();
        for (ContractType type : ContractType.values()) {
            if (enabled(type)) pool.add(type);
        }
        Collections.shuffle(pool);
        int perDay = Math.max(1, Math.min(MAX_PER_DAY, plugin.getConfig().getInt("contracts.per-day", 3)));
        for (int i = 0; i < Math.min(perDay, pool.size()); i++) {
            Active active = new Active(pool.get(i));
            if (active.type == ContractType.STEPS) active.base = stepStat(player);
            daily.contracts.add(active);
        }
    }

    /** Deals a fresh set of contracts today (admin command), forgetting the old ones. */
    public void reroll(Player player) {
        Daily daily = daily(player);
        assign(player, daily);
        dirty = true;
        flush();
    }

    /** Finishes a contract at once (admin command). Returns false if the player has no such contract. */
    public boolean forceComplete(Player player, int index) {
        Daily daily = daily(player);
        if (index < 0 || index >= daily.contracts.size()) return false;
        Active active = daily.contracts.get(index);
        raise(player, active, target(active.type));
        return true;
    }

    /** Adds to every unfinished contract of the type the player has today. */
    public void add(Player player, ContractType type, double amount) {
        if (amount <= 0) return;
        for (Active active : daily(player).contracts) {
            if (active.type != type || active.claimed || isDone(active)) continue;
            raise(player, active, active.progress + amount);
        }
    }

    /** Raises the progress of the type's contracts to at least {@code value} (never lowers it). */
    public void atLeast(Player player, ContractType type, double value) {
        for (Active active : daily(player).contracts) {
            if (active.type != type || active.claimed || isDone(active)) continue;
            raise(player, active, value);
        }
    }

    /** A kill: counts for the kill contract and the streak. */
    public void recordKill(Player killer) {
        Daily daily = daily(killer);
        daily.streak++;
        dirty = true;
        add(killer, ContractType.KILL_PLAYER, 1);
        atLeast(killer, ContractType.KILL_STREAK, daily.streak);
    }

    /** A death ends the kill streak. */
    public void recordDeath(Player victim) {
        Daily daily = daily(victim);
        if (daily.streak != 0) {
            daily.streak = 0;
            dirty = true;
        }
    }

    private void raise(Player player, Active active, double value) {
        int target = target(active.type);
        double next = Math.min(target, value);
        if (next <= active.progress) return;

        boolean wasDone = active.progress >= target;
        active.progress = next;
        dirty = true;
        if (!wasDone && next >= target) {
            player.sendMessage(Component.text("Contract complete: ", NamedTextColor.GREEN)
                    .append(Component.text(active.type.title(), NamedTextColor.YELLOW))
                    .append(Component.text(". Claim your reward from the Contracts NPC.", NamedTextColor.GREEN)));
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
        }
    }

    /** Brings the contracts that are measured rather than counted (steps, turtle armor) up to date. */
    public void refresh(Player player) {
        for (Active active : daily(player).contracts) {
            if (active.claimed || isDone(active)) continue;
            if (active.type == ContractType.STEPS) {
                raise(player, active, Math.max(0, stepStat(player) - active.base) / 100.0); // cm to blocks
            } else if (active.type == ContractType.TURTLE_ARMOR && turtleArmor.isWearingSet(player)) {
                raise(player, active, 1);
            }
        }
    }

    private void pollOnline() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Daily daily = cache.get(player.getUniqueId());
            if (daily == null || !today().equals(daily.day)) continue;
            for (Active active : daily.contracts) {
                if (active.claimed || isDone(active)) continue;
                if (active.type == ContractType.STEPS || active.type == ContractType.TURTLE_ARMOR) {
                    refresh(player);
                    break;
                }
            }
        }
    }

    /** Distance walked, sprinted and crouched, in centimeters. Flying, riding and swimming don't count as steps. */
    private static long stepStat(Player player) {
        return (long) player.getStatistic(Statistic.WALK_ONE_CM)
                + player.getStatistic(Statistic.SPRINT_ONE_CM)
                + player.getStatistic(Statistic.CROUCH_ONE_CM);
    }

    /** Hands over the reward of a finished contract. */
    public ClaimResult claim(Player player, int index) {
        refresh(player);
        Daily daily = daily(player);
        if (index < 0 || index >= daily.contracts.size()) return ClaimResult.INVALID;

        Active active = daily.contracts.get(index);
        if (active.claimed) return ClaimResult.ALREADY_CLAIMED;
        if (!isDone(active)) return ClaimResult.NOT_DONE;

        List<ItemStack> items = rewardItems(player, rewardSpec(active.type));
        if (items.isEmpty()) return ClaimResult.NO_REWARD;

        // Mark it claimed (and save) before handing anything over, so it can never be claimed twice.
        active.claimed = true;
        dirty = true;
        flush();
        boolean stored = false;
        for (ItemStack item : items) {
            for (ItemStack left : player.getInventory().addItem(item.clone()).values()) {
                waiting.add(player.getUniqueId(), left, "a contract");
                stored = true;
            }
        }
        String spec = rewardSpec(active.type);
        lastClaimed = spec.startsWith("tokens:") ? rewardLabel(spec) : items.get(0).effectiveName();
        return stored ? ClaimResult.OK_WAITING : ClaimResult.OK;
    }

    /** How many reward stacks are waiting to be collected. */
    public int waitingCount(UUID player) {
        return waiting.count(player);
    }

    /** Moves as much of the waiting rewards as fits into the inventory. Returns how many items moved. */
    public int collect(Player player) {
        int moved = 0;
        for (CrateClaims.Entry entry : waiting.get(player.getUniqueId())) {
            ItemStack item = entry.item();
            int before = item.getAmount();
            Map<Integer, ItemStack> left = player.getInventory().addItem(item);
            int rest = left.values().stream().mapToInt(ItemStack::getAmount).sum();
            if (rest >= before) continue; // no room for this one, it keeps waiting
            waiting.settle(player.getUniqueId(), entry, left.values());
            moved += before - rest;
        }
        return moved;
    }

    private List<ItemStack> rewardItems(Player player, String spec) {
        String[] parts = spec.split(":", 2);
        String kind = parts[0].trim().toLowerCase(Locale.ROOT);
        String value = parts.length > 1 ? parts[1].trim() : "";
        List<ItemStack> items = new ArrayList<>();
        try {
            switch (kind) {
                case "tier" -> {
                    ItemStack weapon = rewards.randomWeapon(Integer.parseInt(value), player);
                    if (weapon != null) items.add(weapon);
                }
                case "tokens" -> {
                    int left = Integer.parseInt(value);
                    while (left > 0) {
                        int stack = Math.min(left, 64);
                        items.add(killToken.create(stack));
                        left -= stack;
                    }
                }
                case "weapon" -> {
                    List<String> pool = new ArrayList<>(weaponIds(value));
                    Collections.shuffle(pool);
                    for (String id : pool) {
                        ItemStack weapon = rewards.weapon(id); // null if switched off or unknown, so try the next
                        if (weapon != null) {
                            items.add(weapon);
                            break;
                        }
                    }
                }
                default -> plugin.getLogger().warning("Unknown contract reward '" + spec + "' in contracts.yml");
            }
        } catch (NumberFormatException e) {
            plugin.getLogger().warning("Bad contract reward '" + spec + "' in contracts.yml");
        }
        return items;
    }

    /** What a reward is called in the menu ("a random Tier 2 weapon", "8 Kill Tokens", "Soul Totem"). */
    public Component rewardLabel(String spec) {
        String[] parts = spec.split(":", 2);
        String kind = parts[0].trim().toLowerCase(Locale.ROOT);
        String value = parts.length > 1 ? parts[1].trim() : "";
        return switch (kind) {
            case "tier" -> Component.text("Random Tier " + value + " weapon", NamedTextColor.GOLD);
            case "tokens" -> Component.text(value + " Kill Tokens", NamedTextColor.RED);
            case "weapon" -> {
                List<String> ids = weaponIds(value);
                yield ids.size() == 1
                        ? Component.text(rewards.nameOf(ids.get(0)), rewards.colorOf(ids.get(0)))
                        : Component.text("One of these weapons", NamedTextColor.GOLD);
            }
            default -> Component.text(spec, NamedTextColor.GRAY);
        };
    }

    private static List<String> weaponIds(String value) {
        List<String> ids = new ArrayList<>();
        for (String id : value.split(",")) {
            if (!id.isBlank()) ids.add(id.trim());
        }
        return ids;
    }

    /** The names of the weapons a reward picks from, or empty when there is nothing to choose between. */
    public List<Component> rewardChoices(String spec) {
        List<Component> lines = new ArrayList<>();
        if (!spec.startsWith("weapon:")) return lines;
        List<String> ids = weaponIds(spec.substring("weapon:".length()));
        if (ids.size() < 2) return lines;
        for (String id : ids) {
            if (rewards.weapon(id) == null) continue;
            lines.add(Component.text(" - " + rewards.nameOf(id), rewards.colorOf(id)));
        }
        return lines;
    }

    /** What the last successful claim handed over. */
    public Component lastClaimed() {
        return lastClaimed;
    }

    /** Drops a player's contracts from memory (after saving them) when they leave. */
    public void onQuit(Player player) {
        Daily daily = cache.remove(player.getUniqueId());
        if (daily == null) return;
        write(player.getUniqueId(), daily);
        dirty = true;
    }

    private void write(UUID id, Daily daily) {
        String base = "players." + id;
        data.set(base + ".day", daily.day.toString());
        data.set(base + ".streak", daily.streak);
        List<String> lines = new ArrayList<>();
        for (Active active : daily.contracts) {
            lines.add(active.type.id() + "|" + active.progress + "|" + active.claimed + "|" + active.base);
        }
        data.set(base + ".contracts", lines);
    }

    private Daily load(UUID id) {
        String base = "players." + id;
        String day = data.getString(base + ".day");
        if (day == null) return null;

        Daily daily = new Daily();
        try {
            daily.day = LocalDate.parse(day);
        } catch (DateTimeException e) {
            return null;
        }
        daily.streak = data.getInt(base + ".streak", 0);
        for (String line : data.getStringList(base + ".contracts")) {
            String[] parts = line.split("\\|");
            if (parts.length < 4) continue;
            ContractType type = ContractType.byId(parts[0]);
            if (type == null) continue; // a contract that no longer exists
            try {
                Active active = new Active(type);
                active.progress = Double.parseDouble(parts[1]);
                active.claimed = Boolean.parseBoolean(parts[2]);
                active.base = Long.parseLong(parts[3]);
                daily.contracts.add(active);
            } catch (NumberFormatException ignored) {
                // skip a damaged line
            }
        }
        return daily;
    }

    /** Forgets players who have not played for a month, so the file does not grow forever. */
    private void prune() {
        ConfigurationSection players = data.getConfigurationSection("players");
        if (players == null) return;
        LocalDate oldest = today().minusDays(KEEP_DAYS);
        for (String key : players.getKeys(false)) {
            String day = players.getString(key + ".day");
            try {
                if (day == null || LocalDate.parse(day).isBefore(oldest)) players.set(key, null);
            } catch (DateTimeException e) {
                players.set(key, null);
            }
        }
        dirty = true;
    }

    /** Writes the file if anything changed since the last time. */
    public void flush() {
        if (!dirty) return;
        for (Map.Entry<UUID, Daily> entry : cache.entrySet()) write(entry.getKey(), entry.getValue());
        dirty = false;
        AsyncFiles.write(plugin, file, data.saveToString(), () -> dirty = true); // retried on the next flush
    }
}
