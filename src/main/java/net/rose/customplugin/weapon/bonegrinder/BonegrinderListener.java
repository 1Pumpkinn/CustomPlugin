package net.rose.customplugin.weapon.bonegrinder;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.OffhandCover;
import net.rose.customplugin.api.RightClick;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Starts the chain on right-click ({@link ChainSpin}) and blocks offhand use, including F, while the
 * Bonegrinder is held.
 */
public final class BonegrinderListener extends AbilityListener<Bonegrinder> {

    private final ChainSpin chain;

    public BonegrinderListener(WeaponContext context, Bonegrinder weapon, ChainSpin chain) {
        super(context, weapon);
        this.chain = chain;
        denyOffhandWhile(this::usesBothHands);
    }

    /** Marks F as used so an offhand weapon doesn't react to it. */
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
        if (RightClick.yieldsToBlock(event)) return; // let chests and doors open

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

    /** True if held and not disabled by the weapon limit. */
    public boolean usesBothHands(Player player) {
        return wields(player);
    }
}
