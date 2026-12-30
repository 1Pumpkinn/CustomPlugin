package net.rose.customplugin.weapon.krampusfork;

import org.bukkit.Sound;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Hotbar slot locks from the Krampus Fork (one per player). Shown as the vanilla item cooldown; cleared on expiry,
 * death, quit or shutdown.
 */
final class HotbarLocks {

    private record Lock(int slot, Material material, long until, BukkitTask expiry) {
    }

    private final JavaPlugin plugin;
    private final Map<UUID, Lock> locks = new HashMap<>();

    HotbarLocks(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Locks slot 0-8 for {@code seconds}, replacing any existing lock. */
    void lock(Player player, int slot, int seconds) {
        UUID id = player.getUniqueId();
        Lock old = locks.remove(id);
        if (old != null) {
            old.expiry().cancel();
            player.setCooldown(old.material(), 0);
        }

        ItemStack item = player.getInventory().getItem(slot);
        if (item == null || item.getType().isAir()) return;
        Material material = item.getType();

        BukkitTask expiry = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            Lock expired = locks.remove(id);
            if (expired == null || !player.isOnline()) return;
            player.setCooldown(expired.material(), 0);
        }, seconds * 20L);
        locks.put(id, new Lock(slot, material, System.currentTimeMillis() + seconds * 1000L, expiry));

        // cooldown overlay is the only indicator
        player.setCooldown(material, seconds * 20);
        player.playSound(player.getLocation(), Sound.BLOCK_CHAIN_PLACE, 1f, 0.6f);
    }

    /** Item taken from a mannequin, returned when the lock ends. */
    private record HandLock(EquipmentSlot hand, ItemStack item, BukkitTask expiry) {
    }

    private final Map<UUID, HandLock> handLocks = new HashMap<>();

    /**
     * Mannequins have no hotbar, so their held item is taken for {@code seconds}. Returns false if already
     * locked.
     */
    boolean lockMannequin(Mannequin mannequin, int seconds) {
        UUID id = mannequin.getUniqueId();
        if (handLocks.containsKey(id)) return false;
        EntityEquipment equipment = mannequin.getEquipment();
        if (equipment == null) return false;

        EquipmentSlot hand = EquipmentSlot.HAND;
        ItemStack item = equipment.getItem(hand);
        if (item.isEmpty()) {
            hand = EquipmentSlot.OFF_HAND;
            item = equipment.getItem(hand);
        }
        if (item.isEmpty()) {
            showLock(mannequin);
            return true;
        }

        ItemStack held = item.clone();
        EquipmentSlot slot = hand;
        equipment.setItem(slot, new ItemStack(Material.AIR));
        BukkitTask expiry = plugin.getServer().getScheduler().runTaskLater(plugin, () -> returnHand(id), seconds * 20L);
        handLocks.put(id, new HandLock(slot, held, expiry));
        showLock(mannequin);
        return true;
    }

    /** Shows the lock in the world. */
    private static void showLock(Mannequin mannequin) {
        mannequin.getWorld().playSound(mannequin.getLocation(), Sound.BLOCK_CHAIN_PLACE, 1f, 0.6f);
        mannequin.getWorld().spawnParticle(Particle.CRIT, mannequin.getLocation().add(0, 1.0, 0),
                30, 0.3, 0.6, 0.3, 0.1);
    }

    private void returnHand(UUID id) {
        HandLock lock = handLocks.remove(id);
        if (lock == null) return;
        lock.expiry().cancel();
        if (plugin.getServer().getEntity(id) instanceof Mannequin mannequin && mannequin.isValid() && !mannequin.isDead()
                && mannequin.getEquipment() != null) {
            mannequin.getEquipment().setItem(lock.hand(), lock.item());
        }
    }

    /** Locked slot, or -1. */
    int slotOf(Player player) {
        Lock lock = locks.get(player.getUniqueId());
        return lock == null ? -1 : lock.slot();
    }

    boolean isLocked(Player player, int slot) {
        return slot >= 0 && slotOf(player) == slot;
    }

    /** Whether the selected slot is locked. */
    boolean holdingLocked(Player player) {
        return isLocked(player, player.getInventory().getHeldItemSlot());
    }

    /** Re-applies the overlay when a locked item is used. */
    void denied(Player player) {
        Lock lock = locks.get(player.getUniqueId());
        if (lock == null) return;
        int remaining = (int) Math.max(1, (lock.until() - System.currentTimeMillis()) / 50);
        if (player.getCooldown(lock.material()) <= 0) player.setCooldown(lock.material(), remaining);
    }

    void clear(Player player) {
        Lock lock = locks.remove(player.getUniqueId());
        if (lock == null) return;
        lock.expiry().cancel();
        player.setCooldown(lock.material(), 0);
    }

    void shutdown() {
        for (Map.Entry<UUID, Lock> entry : locks.entrySet()) {
            Lock lock = entry.getValue();
            lock.expiry().cancel();
            Player player = plugin.getServer().getPlayer(entry.getKey());
            if (player != null) player.setCooldown(lock.material(), 0);
        }
        locks.clear();
        for (UUID id : new java.util.ArrayList<>(handLocks.keySet())) returnHand(id); // return mannequin items
    }
}
