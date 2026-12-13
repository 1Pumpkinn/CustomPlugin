package net.rose.customPlugin.weapon.krampusfork;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The hotbar slot the Krampus Fork has locked on each player (at most one per player). A lock follows the slot, not
 * the item, and ends by itself after its time, when the player dies or leaves, or when the plugin shuts down.
 */
final class HotbarLocks {

    private record Lock(int slot, long until, BukkitTask expiry) {
    }

    private final JavaPlugin plugin;
    private final Map<UUID, Lock> locks = new HashMap<>();

    HotbarLocks(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Locks the hotbar slot (0-8) of the player for {@code seconds}, replacing a lock they already had. */
    void lock(Player player, int slot, int seconds) {
        UUID id = player.getUniqueId();
        Lock old = locks.remove(id);
        if (old != null) old.expiry().cancel();

        BukkitTask expiry = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (locks.remove(id) == null || !player.isOnline()) return;
            player.sendActionBar(Component.text("Your item is usable again", NamedTextColor.GREEN));
        }, seconds * 20L);
        locks.put(id, new Lock(slot, System.currentTimeMillis() + seconds * 1000L, expiry));

        ItemStack item = player.getInventory().getItem(slot);
        Component name = item == null ? Component.text("item") : item.effectiveName();
        player.sendActionBar(Component.text("Krampus locked your ", NamedTextColor.RED)
                .append(name).append(Component.text(" for " + seconds + "s", NamedTextColor.RED)));
        player.playSound(player.getLocation(), Sound.BLOCK_CHAIN_PLACE, 1f, 0.6f);
    }

    /** The locked hotbar slot, or -1 if the player has none. */
    int slotOf(Player player) {
        Lock lock = locks.get(player.getUniqueId());
        return lock == null ? -1 : lock.slot();
    }

    boolean isLocked(Player player, int slot) {
        return slot >= 0 && slotOf(player) == slot;
    }

    /** The item in the player's selected hotbar slot is the locked one. */
    boolean holdingLocked(Player player) {
        return isLocked(player, player.getInventory().getHeldItemSlot());
    }

    /** Tells the player why nothing happened. */
    void denied(Player player) {
        Lock lock = locks.get(player.getUniqueId());
        if (lock == null) return;
        long seconds = Math.max(1, (lock.until() - System.currentTimeMillis() + 999) / 1000);
        player.sendActionBar(Component.text("This item is locked for " + seconds + "s", NamedTextColor.RED));
    }

    void clear(Player player) {
        Lock lock = locks.remove(player.getUniqueId());
        if (lock != null) lock.expiry().cancel();
    }

    void shutdown() {
        for (Lock lock : locks.values()) lock.expiry().cancel();
        locks.clear();
    }
}
