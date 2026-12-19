package net.rose.customPlugin.weapon.bonegrinder;

import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.RightClick;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.weapon.crimsondaggers.OffhandBlade;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * Bonegrinder.
 * <ul>
 *   <li>Hold right-click: the chain spins, see {@link ChainSpin}. The client repeats the click about every 4 ticks
 *       while the button is held, which is what keeps the chain going. A player whose left button is the "use" key
 *       sends the very same clicks, so nothing here depends on which mouse button it is.</li>
 *   <li>Both hands: while the saw is in the main hand the offhand item is hidden, see {@link OffhandBlade} (the same
 *       trick as the Crimson Daggers' second blade, with an invisible placeholder): gaps, shields, bows, blocks and
 *       the like, and custom weapons too, are not there to use. As a backstop the offhand can't be used (right-click,
 *       blocks, entities, eating) and F does nothing, so an offhand weapon never gets the key either. A weapon that
 *       is hidden is not counted by the weapon limit until the saw is put away.</li>
 * </ul>
 */
public final class BonegrinderListener extends AbilityListener<Bonegrinder> {

    private final ChainSpin chain;
    private final OffhandBlade lock;

    public BonegrinderListener(WeaponContext context, Bonegrinder weapon, ChainSpin chain, OffhandBlade lock) {
        super(context, weapon);
        this.chain = chain;
        this.lock = lock;
    }

    /** F is spent on nothing: the swap is already cancelled, and marking it used keeps an offhand weapon out of it. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (usesBothHands(player)) markOffhandUsed(player);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onHold(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!RightClick.isUse(event) || !weapon.isWeapon(event.getItem())) return;

        Player player = event.getPlayer();
        if (limitDisabled(player, EquipmentSlot.HAND)) return;
        if (RightClick.yieldsToBlock(event)) return; // chests and doors keep working

        chain.hold(player);
    }

    /**
     * Denying the use of the offhand item stops a shield, a bow, food, a block or another weapon's right-click ability
     * (those read the same event, and check that the use was not denied). LOWEST, so it is decided before they run.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onOffhandUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.OFF_HAND) return;
        if (usesBothHands(event.getPlayer())) event.setUseItemInHand(Event.Result.DENY);
    }

    /** Eating or drinking from the offhand, if it somehow got started. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onOffhandConsume(PlayerItemConsumeEvent event) {
        if (event.getHand() != EquipmentSlot.OFF_HAND) return;
        if (usesBothHands(event.getPlayer())) event.setCancelled(true);
    }

    /** Name tags, leads, feeding and the like with the offhand item. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onOffhandUseOnEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.OFF_HAND) return;
        if (usesBothHands(event.getPlayer())) event.setCancelled(true);
    }

    @Override
    protected void onWeaponDropped(Player player) {
        chain.forget(player);
    }

    @Override
    protected void onPlayerDeath(Player player) {
        chain.forget(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        chain.forget(player);
    }

    /** The saw is in the main hand and working (the weapon limit has not disabled it). */
    public boolean usesBothHands(Player player) {
        return weapon.isWeapon(player.getInventory().getItemInMainHand())
                && !limitDisabled(player, EquipmentSlot.HAND);
    }

    /** Re-checks the placeholder a tick later, once whatever moved the saw (a click, a pickup, a scroll) is done. */
    private void syncSoon(Player player) {
        plugin.getServer().getScheduler().runTask(plugin, () -> lock.sync(player));
    }

    @EventHandler
    public void onLockHeld(PlayerItemHeldEvent event) {
        syncSoon(event.getPlayer());
    }

    @EventHandler
    public void onLockJoin(PlayerJoinEvent event) {
        syncSoon(event.getPlayer()); // also removes a placeholder left behind by a crash
    }

    /** The placeholder never stays on a player who leaves, so it is never saved with them. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onLockQuit(PlayerQuitEvent event) {
        lock.clear(event.getPlayer());
    }

    /**
     * The placeholder is never dropped or kept, and the item it was hiding dies with the player like the rest of
     * their items: it is dropped (unless it has Curse of Vanishing), or stays in the offhand with keepInventory. Either
     * way the placeholder is gone with the death, so a hidden weapon stops counting for the weapon limit. Without
     * keepInventory the placeholder is left in the (about to be emptied) inventory until the death notice has read it.
     * HIGHEST, so a death another plugin cancelled is left alone.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLockDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        event.getDrops().removeIf(lock::isBlade);

        ItemStack hidden = lock.takeHidden(player);
        if (event.getKeepInventory()) {
            if (lock.isBlade(player.getInventory().getItemInOffHand())) player.getInventory().setItemInOffHand(null);
            if (hidden != null) player.getInventory().setItemInOffHand(hidden);
        } else if (hidden != null && !hidden.containsEnchantment(Enchantment.VANISHING_CURSE)) {
            event.getDrops().add(hidden);
        }
    }

    /** The placeholder can't be put in an item frame or given to a mob. */
    @EventHandler(ignoreCancelled = true)
    public void onLockUseOnEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() == EquipmentSlot.OFF_HAND
                && lock.isBlade(event.getPlayer().getInventory().getItemInOffHand())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onLockArmorStand(PlayerArmorStandManipulateEvent event) {
        if (lock.isBlade(event.getPlayerItem())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onLockDrop(PlayerDropItemEvent event) {
        if (lock.isBlade(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
            return;
        }
        syncSoon(event.getPlayer()); // the saw itself may have been dropped
    }

    @EventHandler
    public void onLockPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player) syncSoon(player);
    }

    /** The placeholder can't be moved: not picked up, shift-clicked, swapped with F or a number key. */
    @EventHandler(ignoreCancelled = true)
    public void onLockClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;

        boolean touches = lock.isBlade(event.getCurrentItem()) || lock.isBlade(event.getCursor());
        if (event.getClick() == ClickType.SWAP_OFFHAND) {
            touches |= lock.isBlade(player.getInventory().getItemInOffHand());
        }
        if (event.getClick() == ClickType.NUMBER_KEY && event.getHotbarButton() >= 0) {
            touches |= lock.isBlade(player.getInventory().getItem(event.getHotbarButton()));
        }
        if (touches) event.setCancelled(true);
        syncSoon(player);
    }

    @EventHandler(ignoreCancelled = true)
    public void onLockDrag(InventoryDragEvent event) {
        if (lock.isBlade(event.getOldCursor())) event.setCancelled(true);
        if (event.getWhoClicked() instanceof Player player) syncSoon(player);
    }

    /**
     * F with the placeholder in the offhand but not the saw in the main hand would swap it into the main hand. With
     * the saw in the main hand the weapon's own F handler (in the base class) takes the press instead.
     */
    @EventHandler(ignoreCancelled = true)
    public void onLockSwap(PlayerSwapHandItemsEvent event) {
        if (weapon.isWeapon(event.getOffHandItem())) return; // the saw is in the main hand: F is spent on nothing
        if (lock.isBlade(event.getMainHandItem()) || lock.isBlade(event.getOffHandItem())) {
            event.setCancelled(true);
            syncSoon(event.getPlayer());
        }
    }
}
