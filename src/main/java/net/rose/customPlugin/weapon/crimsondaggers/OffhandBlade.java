package net.rose.customPlugin.weapon.crimsondaggers;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.function.Predicate;

/**
 * The second dagger, shown in the offhand while the Crimson Daggers are in the main hand. It is a real item in the
 * offhand slot, but only for show: it is tagged, it can never be moved, dropped, stored or kept (see the handlers in
 * {@link CrimsonDaggersListener}), and {@link #sync} puts it in and takes it out as the daggers come and go.
 *
 * <p>It is never the weapon itself: it has its own tag, not the weapon's, so the weapon limit, shops, lore refreshing
 * and every other weapon system ignore it. A real item in the offhand always wins: nothing is placed over it.
 *
 * <p>If it is ever left behind (a crash, another plugin), {@link #sync} removes it again: on join, and every
 * {@link #CHECK_TICKS} ticks for every online player.
 */
public final class OffhandBlade {

    private static final long CHECK_TICKS = 10L;

    private final JavaPlugin plugin;
    /** Both the item's tag and its resource pack model (customplugin:crimson_daggers_offhand). */
    private final NamespacedKey key;
    private Predicate<Player> wanted = player -> false;
    private BukkitTask task;

    public OffhandBlade(JavaPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "crimson_daggers_offhand");
    }

    /** Starts the safety check. {@code wanted} says whether this player should have the blade right now. */
    public void start(Predicate<Player> wanted) {
        this.wanted = wanted;
        if (task != null) task.cancel();
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) sync(player);
        }, CHECK_TICKS, CHECK_TICKS);
    }

    /** Stops the check and takes the blade off every online player. */
    public void removeAll() {
        if (task != null) task.cancel();
        task = null;
        for (Player player : Bukkit.getOnlinePlayers()) clear(player);
    }

    public boolean isBlade(ItemStack item) {
        if (item == null || item.getType() != Material.NETHERITE_SWORD || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    /** Puts the blade in the offhand if the player should have it and the slot is free; takes it out if not. */
    public void sync(Player player) {
        if (!player.isOnline()) return;
        removeStray(player);

        PlayerInventory inventory = player.getInventory();
        ItemStack offhand = inventory.getItemInOffHand();
        boolean wanted = !player.isDead() && this.wanted.test(player);

        if (isBlade(offhand)) {
            if (!wanted) inventory.setItemInOffHand(null);
        } else if (wanted && offhand.isEmpty()) {
            inventory.setItemInOffHand(create());
        }
    }

    /** Takes the blade out of the player's offhand, inventory and cursor. */
    public void clear(Player player) {
        PlayerInventory inventory = player.getInventory();
        if (isBlade(inventory.getItemInOffHand())) inventory.setItemInOffHand(null);
        removeStray(player);
    }

    /** A blade anywhere but the offhand (the cursor, a slot) is a leftover. */
    private void removeStray(Player player) {
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < 36; slot++) {
            if (isBlade(inventory.getItem(slot))) inventory.setItem(slot, null);
        }
        if (isBlade(player.getItemOnCursor())) player.setItemOnCursor(null);
    }

    private ItemStack create() {
        ItemStack item = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Crimson Daggers", CrimsonDaggers.BLOOD).decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(Component.text("The second blade, for show", NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)));
        meta.setItemModel(key);
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }
}
