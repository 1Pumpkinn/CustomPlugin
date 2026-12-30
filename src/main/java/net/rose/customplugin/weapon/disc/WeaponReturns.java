package net.rose.customplugin.weapon.disc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Returns discs and hats to owners without dropping them. If the inventory is full the item is held until a
 * slot frees, saved on the player if they leave, and added to drops if they die.
 */
public final class WeaponReturns implements Listener {

    private static WeaponReturns instance;

    private final JavaPlugin plugin;
    private final NamespacedKey storeKey;
    private final Map<UUID, List<ItemStack>> pending = new HashMap<>();
    private final BukkitTask task;

    public WeaponReturns(JavaPlugin plugin) {
        this.plugin = plugin;
        this.storeKey = new NamespacedKey(plugin, "pending_weapon_returns");
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        this.task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::retryAll, 20L, 20L);
        instance = this;
        // restore stored items after a reload
        for (Player player : plugin.getServer().getOnlinePlayers()) load(player);
    }

    /** Saves held items to players. Call after weapons shut down. */
    public void shutdown() {
        task.cancel();
        for (Player player : plugin.getServer().getOnlinePlayers()) store(player);
        pending.clear();
        if (instance == this) instance = null;
    }

    /** Returns to the original slot, any slot, or holds it. */
    public static void give(Player owner, ItemStack item, int homeSlot) {
        PlayerInventory inventory = owner.getInventory();
        ItemStack occupant = inventory.getItem(homeSlot);
        if (occupant == null || occupant.isEmpty()) {
            inventory.setItem(homeSlot, item);
            return;
        }
        for (ItemStack leftover : inventory.addItem(item).values()) {
            if (instance != null) {
                instance.hold(owner, leftover);
            } else {
                owner.getWorld().dropItem(owner.getLocation().add(0, 0.5, 0), leftover); // plugin shutting down
            }
        }
    }

    private void hold(Player owner, ItemStack item) {
        pending.computeIfAbsent(owner.getUniqueId(), id -> new ArrayList<>()).add(item);
        notifyWaiting(owner);
    }

    private static void notifyWaiting(Player owner) {
        owner.sendActionBar(Component.text("Your weapon is waiting: free an inventory slot", NamedTextColor.YELLOW));
    }

    private void retryAll() {
        Iterator<Map.Entry<UUID, List<ItemStack>>> players = pending.entrySet().iterator();
        while (players.hasNext()) {
            Map.Entry<UUID, List<ItemStack>> entry = players.next();
            Player player = plugin.getServer().getPlayer(entry.getKey());
            if (player == null || !player.isOnline()) continue; // already stored on quit
            if (player.isDead()) continue;

            List<ItemStack> items = entry.getValue();
            items.removeIf(item -> player.getInventory().addItem(item).isEmpty());
            if (items.isEmpty()) {
                players.remove();
            } else {
                notifyWaiting(player);
            }
        }
    }

    private void store(Player player) {
        List<ItemStack> items = pending.remove(player.getUniqueId());
        if (items == null || items.isEmpty()) return;
        player.getPersistentDataContainer().set(storeKey, PersistentDataType.BYTE_ARRAY,
                ItemStack.serializeItemsAsBytes(items));
    }

    private void load(Player player) {
        byte[] bytes = player.getPersistentDataContainer().get(storeKey, PersistentDataType.BYTE_ARRAY);
        if (bytes == null) return;
        player.getPersistentDataContainer().remove(storeKey);
        List<ItemStack> items = pending.computeIfAbsent(player.getUniqueId(), id -> new ArrayList<>());
        for (ItemStack item : ItemStack.deserializeItemsFromBytes(bytes)) {
            if (item != null && !item.isEmpty()) items.add(item);
        }
    }

    // MONITOR so weapon quit handlers return items first.
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        store(event.getPlayer());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        load(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        List<ItemStack> items = pending.get(event.getEntity().getUniqueId());
        if (items == null || event.getKeepInventory()) return; // keepInventory: keep waiting
        event.getDrops().addAll(items);
        pending.remove(event.getEntity().getUniqueId());
    }
}
