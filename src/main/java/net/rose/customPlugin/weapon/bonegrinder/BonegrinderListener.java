package net.rose.customPlugin.weapon.bonegrinder;

import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.OffhandCover;
import net.rose.customPlugin.api.RightClick;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Bonegrinder.
 * <ul>
 *   <li>Hold right-click: the chain spins, see {@link ChainSpin}. The client repeats the click about every 4 ticks
 *       while the button is held, which is what keeps the chain going. A player whose left button is the "use" key
 *       sends the very same clicks, so nothing here depends on which mouse button it is.</li>
 *   <li>Both hands: while the saw is in the main hand the offhand item is hidden, see {@link OffhandCover} (the same
 *       trick as the Crimson Daggers' second blade, with an invisible placeholder): gaps, shields, bows, blocks and
 *       the like, and custom weapons too, are not there to use. As a backstop the offhand can't be used (right-click,
 *       blocks, entities, eating) and F does nothing, so an offhand weapon never gets the key either. A weapon that
 *       is hidden is not counted by the weapon limit until the saw is put away.</li>
 * </ul>
 */
public final class BonegrinderListener extends AbilityListener<Bonegrinder> {

    private final ChainSpin chain;

    public BonegrinderListener(WeaponContext context, Bonegrinder weapon, ChainSpin chain) {
        super(context, weapon);
        this.chain = chain;
        denyOffhandWhile(this::usesBothHands);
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
}
