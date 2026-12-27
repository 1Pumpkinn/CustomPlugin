package net.rose.customPlugin.weapon.krampusfork;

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
 * The hotbar slot the Krampus Fork has locked on each player (at most one per player). A lock follows the slot, not
 * the item, and ends by itself after its time, when the player dies or leaves, or when the plugin shuts down.
 * <p>
 * The lock is shown as the vanilla item cooldown (the same grey sweep a shield gets after being disabled) on the
 * locked item in the hotbar, so there is no action bar message.
 */
final class HotbarLocks {

    private record Lock(int slot, Material material, long until, BukkitTask expiry) {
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

        // The cooldown overlay on the item in the hotbar is the only indicator of the lock.
        player.setCooldown(material, seconds * 20);
        player.playSound(player.getLocation(), Sound.BLOCK_CHAIN_PLACE, 1f, 0.6f);
    }

    /** What a mannequin had in its hand when it was locked, put back when the lock ends. */
    private record HandLock(EquipmentSlot hand, ItemStack item, BukkitTask expiry) {
    }

    private final Map<UUID, HandLock> handLocks = new HashMap<>();

    /**
     * A mannequin has no hotbar, so its "locked item" is whatever it holds: the main hand (or the offhand when the main
     * hand is empty) is taken away for {@code seconds} and put back afterwards. An empty-handed mannequin has nothing
     * to take, but the hit still lands so the ability can be tested on it. Returns false if it is already locked.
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

    /** A mannequin has no cooldown overlay to see, so the lock is shown in the world. */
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

    /**
     * Called when the player tries to use the locked item. There is no message: the cooldown overlay in the hotbar
     * already shows the lock, so this only re-applies it in case something (another plugin, a client desync) cleared it.
     */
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
        for (UUID id : new java.util.ArrayList<>(handLocks.keySet())) returnHand(id); // mannequins get their item back
    }
}
