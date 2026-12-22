package net.rose.customPlugin.api;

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
 * A placeholder item that covers the offhand slot while a weapon wants it: the Crimson Daggers' second blade, or the
 * empty slot of the two-handed Bonegrinder. It is a real item in the offhand slot, but only for show: it is tagged, it
 * can never be moved, dropped, stored or kept (this class cancels those once {@link #start}ed), and {@link #sync} puts
 * it in and takes it out as the weapon comes and goes.
 *
 * <p>It is never the weapon itself: it has its own tag, not the weapon's, so the weapon limit, shops, lore refreshing
 * and every other weapon system ignore it.
 *
 * <p>An item already in the offhand is hidden while the weapon is out: it is saved on the player (their persistent
 * data, which is written together with their inventory) and put back when the weapon is put away. Custom weapons can
 * be left alone, see {@link #start}.
 *
 * <p>If it is ever left behind (a crash, another plugin), {@link #sync} removes it again: on join, and every
 * {@link #CHECK_TICKS} ticks for every online player.
 *
 * <p>Every instance remembers its tag in {@link #ALL_KEYS}, and an instance never hides another instance's placeholder
 * (it waits until that one is taken out), so swapping straight from one weapon to another can't leave a placeholder
 * stored as somebody's "hidden item".
 */
public final class OffhandCover implements Listener {

    private static final long CHECK_TICKS = 10L;

    /** The tag of every placeholder in use, see {@link #isOtherPlaceholder}. */
    private static final Set<NamespacedKey> ALL_KEYS = ConcurrentHashMap.newKeySet();

    private final JavaPlugin plugin;
    /** Both the item's tag and its resource pack model (customplugin:<tagName>). */
    private final NamespacedKey key;
    /** Player data holding the offhand item the cover is hiding. */
    private final NamespacedKey hiddenKey;
    private final Material material;
    private final Component displayName;
    private final Component lore;
    /** The tag that says which weapon a placeholder covers, see {@link #countHiddenAs}. Null: it covers nothing. */
    private NamespacedKey coverTag;
    private Function<ItemStack, String> coverId = item -> null;
    private Predicate<ItemStack> neverHide = item -> false;
    private Predicate<Player> wanted = player -> false;
    private BukkitTask task;

    /**
     * @param plugin     the plugin that owns the tags
     * @param tagName    the placeholder's tag and resource pack model (customplugin:&lt;tagName&gt;)
     * @param hiddenName the player data entry that holds the item it covers
     * @param material   the vanilla item it is built on (pick one that does nothing when used)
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
     * Makes a placeholder remember the weapon it hides: when the hidden item is a custom weapon, {@code weaponIdOf}
     * gives its id (or null for anything else) and the placeholder carries it under {@code tag}, with the same amount.
     * The tag has to be registered with {@code Customs.registerCoverTag}, so the weapon limit keeps counting
     * the hidden weapon.
     */
    public void countHiddenAs(NamespacedKey tag, Function<ItemStack, String> weaponIdOf) {
        this.coverTag = tag;
        this.coverId = weaponIdOf;
    }

    /**
     * Registers the protection handlers and starts the safety check. {@code wanted} says whether this player should have the cover right now,
     * {@code neverHide} which offhand items are left alone.
     */
    public void start(Predicate<Player> wanted, Predicate<ItemStack> neverHide) {
        this.wanted = wanted;
        this.neverHide = neverHide;
        if (task != null) task.cancel();
        HandlerList.unregisterAll(this); // never registered twice
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) sync(player);
        }, CHECK_TICKS, CHECK_TICKS);
    }

    /** Stops the check and the handlers, and takes the cover off every online player. */
    public void removeAll() {
        if (task != null) task.cancel();
        task = null;
        HandlerList.unregisterAll(this);
        for (Player player : Bukkit.getOnlinePlayers()) clear(player);
    }

    /* ---- Keeping the placeholder in step, and keeping it where it is (registered by start) ---- */

    /** Re-checks the placeholder a tick later, once whatever moved the weapon (a click, a pickup, a scroll) is done. */
    private void syncSoon(Player player) {
        plugin.getServer().getScheduler().runTask(plugin, () -> sync(player));
    }

    @EventHandler
    public void onHeld(PlayerItemHeldEvent event) {
        syncSoon(event.getPlayer());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        syncSoon(event.getPlayer()); // also removes a placeholder left behind by a crash
    }

    /** The placeholder never stays on a player who leaves, so it is never saved with them. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(PlayerQuitEvent event) {
        clear(event.getPlayer());
    }

    /**
     * The placeholder is never dropped or kept, and the item it was hiding dies with the player like the rest of
     * their items: it is dropped (unless it has Curse of Vanishing), or stays in the offhand with keepInventory.
     * Without keepInventory the placeholder is left in the (about to be emptied) inventory until the death notice has
     * read it, so a hidden weapon is named there. HIGHEST, so a death another plugin cancelled is left alone.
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

    /** The placeholder can't be put in an item frame or given to a mob. */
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
        syncSoon(event.getPlayer()); // the weapon itself may have been dropped
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player) syncSoon(player);
    }

    /** The placeholder can't be moved: not picked up, shift-clicked, swapped with F or a number key. */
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

    /**
     * F with the placeholder in the offhand but not the weapon in the main hand would swap it into the main hand.
     * HIGH and ignoreCancelled: with the weapon in hand, its own F handler ({@link AbilityListener}, NORMAL) has
     * already cancelled the swap and taken the press, so this does not run.
     */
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

    /** A placeholder of a different instance (the other weapon's): not ours to hide, and not ours to remove. */
    private boolean isOtherPlaceholder(ItemStack item) {
        if (item == null || item.isEmpty() || !item.hasItemMeta()) return false;
        var data = item.getItemMeta().getPersistentDataContainer();
        for (NamespacedKey other : ALL_KEYS) {
            if (!other.equals(key) && data.has(other, PersistentDataType.BYTE)) return true;
        }
        return false;
    }

    /** Puts the cover in the offhand if the player should have it, hiding what was there; takes it out if not. */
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
                restore(player); // only matters if something is somehow still hidden: never overwrite it
                player.getPersistentDataContainer()
                        .set(hiddenKey, PersistentDataType.BYTE_ARRAY, offhand.serializeAsBytes());
            }
            inventory.setItemInOffHand(create(offhand));
        }
    }

    /** Takes the cover off the player and gives back whatever it was hiding. */
    public void clear(Player player) {
        PlayerInventory inventory = player.getInventory();
        if (isCover(inventory.getItemInOffHand())) inventory.setItemInOffHand(null);
        removeStray(player);
        restore(player);
    }

    /** Removes and returns the hidden item, or null if there is none. The caller must put it somewhere. */
    public ItemStack takeHidden(Player player) {
        byte[] data = player.getPersistentDataContainer().get(hiddenKey, PersistentDataType.BYTE_ARRAY);
        if (data == null) return null;
        player.getPersistentDataContainer().remove(hiddenKey);
        return ItemStack.deserializeBytes(data);
    }

    /** Back into the offhand, or the inventory (the floor if full) when something else is there now. */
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

    /** A cover anywhere but the offhand (the cursor, a slot) is a leftover. */
    private void removeStray(Player player) {
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < 36; slot++) {
            if (isCover(inventory.getItem(slot))) inventory.setItem(slot, null);
        }
        if (isCover(player.getItemOnCursor())) player.setItemOnCursor(null);
    }

    /** A new placeholder over {@code covered} (the item it is about to hide; empty if none). */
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
