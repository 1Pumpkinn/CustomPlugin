package net.rose.customplugin.api;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Placeholder item covering the offhand (Crimson Daggers' second blade, Bonegrinder's empty hand). It can't be
 * moved or kept, and has its own tag so other weapon systems ignore it.
 *
 * <p>A real offhand item is stored in the player's data and restored afterwards. Leftovers are removed on join and
 * by a periodic check. Instances never hide each other's placeholders.
 */
public final class OffhandCover implements Listener {

    private static final long CHECK_TICKS = 10L;

    /** All placeholder tags. */
    private static final Set<NamespacedKey> ALL_KEYS = ConcurrentHashMap.newKeySet();

    /** Started instances, for {@link #uncover}. */
    private static final Set<OffhandCover> ACTIVE = ConcurrentHashMap.newKeySet();

    private final JavaPlugin plugin;
    /** Item tag and model (customplugin:<tagName>). */
    private final NamespacedKey key;
    /** Player data for the hidden item. */
    private final NamespacedKey hiddenKey;
    private final Material material;
    private final Component displayName;
    private final Component lore;
    /** Tag naming the covered weapon, see {@link #countHiddenAs}. Null if none. */
    private NamespacedKey coverTag;
    private Function<ItemStack, String> coverId = item -> null;
    private Predicate<ItemStack> neverHide = item -> false;
    private Predicate<Player> wanted = player -> false;
    private BukkitTask task;

    /**
     * @param tagName    item tag and model (customplugin:&lt;tagName&gt;)
     * @param hiddenName player data key for the hidden item
     * @param material   base item (should do nothing when used)
     */
    public OffhandCover(JavaPlugin plugin, String tagName, String hiddenName, Material material,
                        Component displayName, Component lore) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, tagName);
        this.hiddenKey = new NamespacedKey(plugin, hiddenName);
        this.material = material;
        this.displayName = displayName;
        this.lore = lore;
        ALL_KEYS.add(key);
    }

    /**
     * Tags the placeholder with the hidden weapon's id so the weapon limit still counts it. Register {@code tag} with
     * {@code Customs.registerCoverTag}.
     */
    public void countHiddenAs(NamespacedKey tag, Function<ItemStack, String> weaponIdOf) {
        this.coverTag = tag;
        this.coverId = weaponIdOf;
    }

    /**
     * Registers handlers and starts the check. {@code wanted} says who gets the cover, {@code neverHide} which items
     * stay.
     */
    public void start(Predicate<Player> wanted, Predicate<ItemStack> neverHide) {
        this.wanted = wanted;
        this.neverHide = neverHide;
        if (task != null) task.cancel();
        HandlerList.unregisterAll(this); // never register twice
        ACTIVE.add(this);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) sync(player);
        }, CHECK_TICKS, CHECK_TICKS);
    }

    /** Stops and removes all covers. */
    public void removeAll() {
        if (task != null) task.cancel();
        task = null;
        ACTIVE.remove(this);
        HandlerList.unregisterAll(this);
        for (Player player : Bukkit.getOnlinePlayers()) clear(player);
    }

    /* ---- Keeping the placeholder in step, and keeping it where it is (registered by start) ---- */

    /** Syncs next tick, after the change has happened. */
    private void syncSoon(Player player) {
        plugin.getServer().getScheduler().runTask(plugin, () -> sync(player));
    }

    @EventHandler
    public void onHeld(PlayerItemHeldEvent event) {
        syncSoon(event.getPlayer());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        syncSoon(event.getPlayer()); // also removes crash leftovers
    }

    /** Removed before quit so it isn't saved. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(PlayerQuitEvent event) {
        clear(event.getPlayer());
    }

    /**
     * Placeholder is never dropped; the hidden item drops as normal (or stays with keepInventory). Removed late so
     * the death notice can read it.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        event.getDrops().removeIf(this::isCover);

        ItemStack hidden = takeHidden(player);
        if (event.getKeepInventory()) {
            if (isCover(player.getInventory().getItemInOffHand())) player.getInventory().setItemInOffHand(null);
            if (hidden != null) player.getInventory().setItemInOffHand(hidden);
        } else if (hidden != null && !hidden.containsEnchantment(Enchantment.VANISHING_CURSE)) {
            event.getDrops().add(hidden);
        }
    }

    /** No item frames or mobs. */
    @EventHandler(ignoreCancelled = true)
    public void onUseOnEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() == EquipmentSlot.OFF_HAND
                && isCover(event.getPlayer().getInventory().getItemInOffHand())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        if (isCover(event.getPlayerItem())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (isCover(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
            return;
        }
        syncSoon(event.getPlayer()); // weapon may have been dropped
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player) syncSoon(player);
    }

    /** The placeholder can't be moved. */
    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;

        boolean touches = isCover(event.getCurrentItem()) || isCover(event.getCursor());
        if (event.getClick() == ClickType.SWAP_OFFHAND) {
            touches |= isCover(player.getInventory().getItemInOffHand());
        }
        if (event.getClick() == ClickType.NUMBER_KEY && event.getHotbarButton() >= 0) {
            touches |= isCover(player.getInventory().getItem(event.getHotbarButton()));
        }
        if (touches) event.setCancelled(true);
        syncSoon(player);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (isCover(event.getOldCursor())) event.setCancelled(true);
        if (event.getWhoClicked() instanceof Player player) syncSoon(player);
    }

    /** Blocks F from moving the placeholder when the weapon isn't held. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (isCover(event.getMainHandItem()) || isCover(event.getOffHandItem())) {
            event.setCancelled(true);
            syncSoon(event.getPlayer());
        }
    }

    public boolean isCover(ItemStack item) {
        if (item == null || item.getType() != material || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    /** Another instance's placeholder. */
    private boolean isOtherPlaceholder(ItemStack item) {
        if (item == null || item.isEmpty() || !item.hasItemMeta()) return false;
        var data = item.getItemMeta().getPersistentDataContainer();
        for (NamespacedKey other : ALL_KEYS) {
            if (!other.equals(key) && data.has(other, PersistentDataType.BYTE)) return true;
        }
        return false;
    }

    /** Adds or removes the cover as needed. */
    public void sync(Player player) {
        if (!player.isOnline() || player.isDead()) return; // see onDeath
        removeStray(player);

        PlayerInventory inventory = player.getInventory();
        ItemStack offhand = inventory.getItemInOffHand();

        if (!wanted.test(player)) {
            clear(player);
        } else if (!isCover(offhand)) {
            if (!offhand.isEmpty() && (neverHide.test(offhand) || isOtherPlaceholder(offhand))) return;
            if (!offhand.isEmpty()) {
                restore(player); // never overwrite a hidden item
                player.getPersistentDataContainer()
                        .set(hiddenKey, PersistentDataType.BYTE_ARRAY, offhand.serializeAsBytes());
            }
            inventory.setItemInOffHand(create(offhand));
        }
    }

    /** Removes the cover and restores the item. */
    public void clear(Player player) {
        PlayerInventory inventory = player.getInventory();
        if (isCover(inventory.getItemInOffHand())) inventory.setItemInOffHand(null);
        removeStray(player);
        restore(player);
    }

    /** Removes any instance's cover from the player and restores the real item. */
    static void uncover(Player player) {
        for (OffhandCover cover : ACTIVE) cover.clear(player);
    }

    /** Takes the hidden item (or null); the caller must place it. */
    public ItemStack takeHidden(Player player) {
        byte[] data = player.getPersistentDataContainer().get(hiddenKey, PersistentDataType.BYTE_ARRAY);
        if (data == null) return null;
        player.getPersistentDataContainer().remove(hiddenKey);
        return ItemStack.deserializeBytes(data);
    }

    /** Restores to offhand, inventory or floor. */
    private void restore(Player player) {
        ItemStack hidden = takeHidden(player);
        if (hidden == null) return;

        PlayerInventory inventory = player.getInventory();
        ItemStack offhand = inventory.getItemInOffHand();
        if (offhand.isEmpty() || isCover(offhand)) {
            inventory.setItemInOffHand(hidden);
        } else {
            for (ItemStack left : inventory.addItem(hidden).values()) {
                player.getWorld().dropItem(player.getLocation(), left);
            }
        }
    }

    /** Removes covers outside the offhand. */
    private void removeStray(Player player) {
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < 36; slot++) {
            if (isCover(inventory.getItem(slot))) inventory.setItem(slot, null);
        }
        if (isCover(player.getItemOnCursor())) player.setItemOnCursor(null);
    }

    /** New placeholder over {@code covered}. */
    private ItemStack create(ItemStack covered) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(displayName);
        meta.lore(List.of(lore));
        meta.setItemModel(key);
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        String weaponId = coverTag == null || covered == null || covered.isEmpty() ? null : coverId.apply(covered);
        if (weaponId != null) {
            meta.getPersistentDataContainer().set(coverTag, PersistentDataType.STRING, weaponId);
        }
        item.setItemMeta(meta);
        if (weaponId != null) item.setAmount(Math.max(1, Math.min(covered.getAmount(), item.getMaxStackSize())));
        return item;
    }
}
