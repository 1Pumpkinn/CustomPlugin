package net.rose.customPlugin.weapon.bonegrinder;

import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.RightClick;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Bonegrinder.
 * <ul>
 *   <li>Hold right-click: the chain spins, see {@link ChainSpin}. The client repeats the click about every 4 ticks
 *       while the button is held, which is what keeps the chain going. A player whose left button is the "use" key
 *       sends the very same clicks, so nothing here depends on which mouse button it is.</li>
 *   <li>Both hands: while the saw is in the main hand the offhand item can't be used (right-click, blocks, entities)
 *       and F does nothing, so an offhand weapon doesn't get the key either.</li>
 * </ul>
 */
public final class BonegrinderListener extends AbilityListener<Bonegrinder> {

    private final ChainSpin chain;

    public BonegrinderListener(WeaponContext context, Bonegrinder weapon, ChainSpin chain) {
        super(context, weapon);
        this.chain = chain;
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
    private boolean usesBothHands(Player player) {
        return weapon.isWeapon(player.getInventory().getItemInMainHand())
                && !limitDisabled(player, EquipmentSlot.HAND);
    }
}
