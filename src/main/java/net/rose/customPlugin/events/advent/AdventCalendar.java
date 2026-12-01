package net.rose.customPlugin.events.advent;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * The advent calendar: which reward sits behind which door, when a door opens and which doors a player has opened.
 *
 * <p>Day 1 is the date set by {@code advent.start-month} / {@code advent.start-day} in config.yml (December 1st by
 * default), day 2 the next day, and so on. The day switches over at midnight in {@code advent.timezone}, which is
 * North American Eastern time (America/Toronto) by default.
 *
 * <p>A door can only be claimed on its own day. If a player misses a day, that door is gone for good (the menu just
 * plays a sound when they click it). A new year starts a fresh calendar.
 *
 * <p>What a player has opened is saved on the player (a bit per day, one number per year), so there is no file to
 * manage. Rewards are registered in {@code CustomPlugin.onEnable}, one line per day.
 */
public final class AdventCalendar {

    public static final int DAYS = 24;

    public record Reward(String label, Supplier<ItemStack> item) {
    }

    public enum Result {
        OPENED, NO_REWARD, LOCKED, MISSED, ALREADY_OPENED, INVENTORY_FULL
    }

    private final JavaPlugin plugin;
    private final Map<Integer, Reward> rewards = new TreeMap<>();

    public AdventCalendar(JavaPlugin plugin) {
        this.plugin = plugin;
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
        rewards.put(day, new Reward(label, item));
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

    /** Door's day has come (today or earlier). */
    public boolean isUnlocked(Player player, int day) {
        return unlockAll() || currentDay(player) >= day;
    }

    /** Door's day has passed without it being claimed: it can't be claimed any more. */
    public boolean isMissed(Player player, int day) {
        return !unlockAll() && currentDay(player) > day && !isClaimed(player, day);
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
        player.getPersistentDataContainer().set(claimedKey(player), PersistentDataType.INTEGER, before | bit(day));
        if (!inventory.addItem(item).isEmpty()) {
            // Didn't fit after all: give the door back instead of losing the reward.
            player.getPersistentDataContainer().set(claimedKey(player), PersistentDataType.INTEGER, before);
            return Result.INVENTORY_FULL;
        }
        return Result.OPENED;
    }

    /** Closes a door again so it can be claimed once more (testing, or fixing a mistake). */
    public void reset(Player player, int day) {
        PersistentDataContainer data = player.getPersistentDataContainer();
        data.set(claimedKey(player), PersistentDataType.INTEGER, claimedMask(player) & ~bit(day));
    }

    public void resetAll(Player player) {
        player.getPersistentDataContainer().remove(claimedKey(player));
    }

    private int claimedMask(Player player) {
        return player.getPersistentDataContainer().getOrDefault(claimedKey(player), PersistentDataType.INTEGER, 0);
    }

    private NamespacedKey claimedKey(Player player) {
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
