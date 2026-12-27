package net.rose.customplugin.feature.events.advent;

import net.rose.customplugin.util.AsyncFiles;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The advent calendar: which reward sits behind which door, when a door opens and which doors a player has opened.
 *
 * <p>Day 1 is the date set by {@code advent.start-month} / {@code advent.start-day} in config.yml (December 1st by
 * default), day 2 the next day, and so on. The day switches over at midnight in {@code advent.timezone}, which is
 * North American Eastern time (America/Toronto) by default.
 *
 * <p>A door can only be claimed on its own day, except the last one, which stays open
 * for {@code advent.last-day-late} days after it (3 by default). If a player misses a day, that door is gone for good (the menu just
 * plays a sound when they click it). A new year starts a fresh calendar.
 *
 * <p>What a player has opened is saved in {@code advent-claims.yml} in the plugin folder (a bit per day, one number
 * per year, per player UUID). The file is written the moment a door is opened or reset and again when the plugin is
 * disabled, so a restart, stop or crash never forgets a claimed day. The same number is also kept on the player (the
 * old storage), and a day counts as opened if either place has it, so claims made before this file existed are kept.
 * Rewards are registered in {@code net.rose.customplugin.CustomPlugin.onEnable}, one line per day.
 */
public final class AdventCalendar {

    public static final int DAYS = 25;

    /** What a door gives. {@code bonus} is a second reward that is not an item (a rank), or null. */
    public record Reward(String label, Supplier<ItemStack> item, Bonus bonus) {
    }

    public record Bonus(String label, Consumer<Player> give) {
    }

    public enum Result {
        OPENED, NO_REWARD, LOCKED, MISSED, ALREADY_OPENED, INVENTORY_FULL
    }

    private final JavaPlugin plugin;
    private final Map<Integer, Reward> rewards = new TreeMap<>();
    private final File claimsFile;
    private final YamlConfiguration claims;
    private BiConsumer<Player, ItemStack> claimListener;

    public AdventCalendar(JavaPlugin plugin) {
        this.plugin = plugin;
        this.claimsFile = new File(plugin.getDataFolder(), "advent-claims.yml");
        this.claims = YamlConfiguration.loadConfiguration(claimsFile);
    }

    /** Called with the player and the reward every time a door is opened (the season carryover writes it down). */
    public void onClaim(BiConsumer<Player, ItemStack> listener) {
        this.claimListener = listener;
    }

    /** Writes the claimed doors to disk. Called after every change and when the plugin shuts down. */
    public synchronized void save() {
        AsyncFiles.write(plugin, claimsFile, claims.saveToString());
    }

    /**
     * Puts a reward behind a door.
     *
     * @param day   1 to {@value #DAYS}
     * @param label what the reward is called in chat ("8 Kill Tokens")
     * @param item  makes a fresh copy of the reward every time it is needed; may return null if it can't be made
     */
    public void addReward(int day, String label, Supplier<ItemStack> item) {
        if (day < 1 || day > DAYS) throw new IllegalArgumentException("Advent day must be 1 to " + DAYS + ", not " + day);
        rewards.put(day, new Reward(label, item, null));
    }

    /** Adds a second reward to a door that already has one; it is given when the door is opened. */
    public void addBonus(int day, String label, Consumer<Player> give) {
        Reward reward = rewards.get(day);
        if (reward == null) throw new IllegalStateException("Advent day " + day + " has no reward to add a bonus to");
        rewards.put(day, new Reward(reward.label(), reward.item(), new Bonus(label, give)));
    }

    public Reward reward(int day) {
        return rewards.get(day);
    }

    /** The time zone the calendar runs in (config {@code advent.timezone}, North American Eastern time by default). */
    public ZoneId zone() {
        try {
            return ZoneId.of(plugin.getConfig().getString("advent.timezone", "America/Toronto"));
        } catch (DateTimeException e) {
            return ZoneId.of("America/Toronto");
        }
    }

    public LocalDate today() {
        return LocalDate.now(zone());
    }

    private LocalDate startDate(int year) {
        int month = plugin.getConfig().getInt("advent.start-month", 12);
        int dayOfMonth = plugin.getConfig().getInt("advent.start-day", 1);
        try {
            return LocalDate.of(year, month, dayOfMonth);
        } catch (DateTimeException e) {
            return LocalDate.of(year, 12, 1);
        }
    }

    /** The date a door opens on (and the only day it can be claimed), in the player's current year. */
    public LocalDate openDate(Player player, int day) {
        return startDate(today().getYear()).plusDays(day - 1L);
    }

    /** Which day of the calendar it is for the player: 0 or less before it starts, above {@value #DAYS} once it is over. */
    public int currentDay(Player player) {
        LocalDate today = today();
        return (int) ChronoUnit.DAYS.between(startDate(today.getYear()), today) + 1;
    }

    private boolean unlockAll() {
        return plugin.getConfig().getBoolean("advent.unlock-all", false);
    }

    /** How many days after its date a door can still be opened: only the last door (the 25th) stays open. */
    private int daysLate(int day) {
        return day == DAYS ? Math.max(0, plugin.getConfig().getInt("advent.last-day-late", 3)) : 0;
    }

    /** Door's day has come (today or earlier). */
    public boolean isUnlocked(Player player, int day) {
        return unlockAll() || currentDay(player) >= day;
    }

    /** Door's day has passed without it being claimed: it can't be claimed any more. */
    public boolean isMissed(Player player, int day) {
        return !unlockAll() && currentDay(player) > day + daysLate(day) && !isClaimed(player, day);
    }

    public boolean isClaimed(Player player, int day) {
        return (claimedMask(player) & bit(day)) != 0;
    }

    public int claimedCount(Player player) {
        return Integer.bitCount(claimedMask(player));
    }

    /** Opens the door for the player and hands over the reward, if everything allows it. */
    public Result claim(Player player, int day) {
        Reward reward = rewards.get(day);
        if (reward == null) return Result.NO_REWARD;
        if (isClaimed(player, day)) return Result.ALREADY_OPENED;
        if (!isUnlocked(player, day)) return Result.LOCKED;
        if (isMissed(player, day)) return Result.MISSED;

        ItemStack item = reward.item().get();
        if (item == null || item.isEmpty()) return Result.NO_REWARD;

        PlayerInventory inventory = player.getInventory();
        if (!fits(inventory, item)) return Result.INVENTORY_FULL;

        // Mark the door as opened first, then hand the reward over: whatever happens next, it can't be claimed twice.
        int before = claimedMask(player);
        setMask(player, before | bit(day));
        if (!inventory.addItem(item).isEmpty()) {
            // Didn't fit after all: give the door back instead of losing the reward.
            setMask(player, before);
            return Result.INVENTORY_FULL;
        }
        if (claimListener != null) claimListener.accept(player, item.clone());
        if (reward.bonus() != null) reward.bonus().give().accept(player);
        return Result.OPENED;
    }

    /** Closes a door again so it can be claimed once more (testing, or fixing a mistake). */
    public void reset(Player player, int day) {
        setMask(player, claimedMask(player) & ~bit(day));
    }

    public void resetAll(Player player) {
        setMask(player, 0);
    }

    /** What the player has opened this year: the saved file and the player's own data, combined. */
    private int claimedMask(Player player) {
        int fromFile = claims.getInt(path(player), 0);
        int fromPlayer = player.getPersistentDataContainer()
                .getOrDefault(claimedKey(), PersistentDataType.INTEGER, 0);
        return fromFile | fromPlayer;
    }

    /** Stores the mask in both places and writes the file straight away. */
    private synchronized void setMask(Player player, int mask) {
        claims.set(path(player), mask);
        PersistentDataContainer data = player.getPersistentDataContainer();
        if (mask == 0) {
            data.remove(claimedKey());
        } else {
            data.set(claimedKey(), PersistentDataType.INTEGER, mask);
        }
        save();
    }

    private String path(Player player) {
        UUID id = player.getUniqueId();
        return id + "." + today().getYear();
    }

    private NamespacedKey claimedKey() {
        return new NamespacedKey(plugin, "advent_" + today().getYear());
    }

    private static int bit(int day) {
        return 1 << (day - 1);
    }

    /** Whether the whole stack fits in the main inventory (hotbar and storage), without touching it. */
    private static boolean fits(PlayerInventory inventory, ItemStack item) {
        int room = 0;
        for (ItemStack slot : inventory.getStorageContents()) {
            if (slot == null || slot.isEmpty()) {
                room += item.getMaxStackSize();
            } else if (slot.isSimilar(item)) {
                room += Math.max(0, slot.getMaxStackSize() - slot.getAmount());
            }
            if (room >= item.getAmount()) return true;
        }
        return false;
    }
}
