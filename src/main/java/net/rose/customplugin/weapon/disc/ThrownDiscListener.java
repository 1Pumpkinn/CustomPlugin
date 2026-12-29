package net.rose.customplugin.weapon.disc;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.HeldWeapon;
import net.rose.customplugin.api.PrimedAbility;
import net.rose.customplugin.api.RightClick;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.function.Consumer;

/**
 * Base listener for a weapon thrown with right-click that flies back, see {@link ZeusDiscFlight}: the Zeus Disc, the
 * Magnetic Disc and the Hat. It handles the click, takes the weapon out of the hand, gives it back if the throw fails,
 * and brings it home when the thrower leaves or the plugin shuts down.
 */
public abstract class ThrownDiscListener<W extends CustomWeapon> extends AbilityListener<W> {

    protected final DiscFlights flights = new DiscFlights();

    protected ThrownDiscListener(WeaponContext context, W weapon) {
        super(context, weapon);
    }

    /**
     * Starts the flight of {@code held}, passing {@code onEnd} on as its end handler. {@code primed} says whether
     * this throw spends the {@link #throwAbility}.
     */
    protected abstract ZeusDiscFlight launch(Player player, HeldWeapon held, boolean primed,
                                             Consumer<ZeusDiscFlight> onEnd);

    /** The ability the next throw spends, or null for none. */
    protected PrimedAbility throwAbility() {
        return null;
    }

    /** Whether the player may throw now. Default: one in the air at a time. */
    protected boolean canThrow(Player player) {
        return !flights.isFlying(player);
    }

    // Not ignoreCancelled: a click on air has no block to use, so Bukkit reports it as cancelled from the start.
    // What matters is whether another plugin denied using the item.
    @EventHandler(priority = EventPriority.HIGH)
    public final void onThrowClick(PlayerInteractEvent event) {
        if (!RightClick.isUse(event) || !weapon.isWeapon(event.getItem())) return;
        if (RightClick.yieldsToBlock(event)) return; // chests, doors, buttons... still work like normal

        event.setCancelled(true);
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR || AbilityZone.contains(player)) return;
        throwDisc(player, event.getHand());
    }

    /** Takes the weapon out of the player's hand and throws it; it is handed back when the flight ends. */
    private void throwDisc(Player player, EquipmentSlot hand) {
        if (!canThrow(player)) return;

        HeldWeapon held = HeldWeapon.take(player, hand, weapon);
        if (held == null) return;

        PrimedAbility ability = throwAbility();
        boolean primed = ability != null && ability.disarm(player);
        try {
            flights.launch(player, onEnd -> launch(player, held, primed, onEnd));
        } catch (Throwable t) {
            held.restoreAfterFailure(player, plugin, t);
            if (primed) ability.rearm(player);
            return;
        }
        if (primed) ability.startCooldown(player);
    }

    /** A weapon in the air would be lost if the player left, so it comes home first. Call super when overriding. */
    @Override
    protected void onPlayerQuit(Player player) {
        flights.end(player);
    }

    /** Ends every flight (each weapon goes back to its thrower); call from onDisable. */
    public void shutdown() {
        flights.endAll();
    }
}
