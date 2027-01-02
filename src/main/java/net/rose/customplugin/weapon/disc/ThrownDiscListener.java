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

/** Base listener for thrown weapons that return (Zeus Disc, Magnetic Disc, Hat). */
public abstract class ThrownDiscListener<W extends CustomWeapon> extends AbilityListener<W> {

    protected final DiscFlights flights = new DiscFlights();

    protected ThrownDiscListener(WeaponContext context, W weapon) {
        super(context, weapon);
    }

    /** Starts the flight. {@code primed} means this throw uses {@link #throwAbility}. */
    protected abstract ZeusDiscFlight launch(Player player, HeldWeapon held, boolean primed,
                                             Consumer<ZeusDiscFlight> onEnd);

    /** Ability used by the next throw, or null. */
    protected PrimedAbility throwAbility() {
        return null;
    }

    /** Default: one in the air at a time. */
    protected boolean canThrow(Player player) {
        return !flights.isFlying(player);
    }

    // Not ignoreCancelled: air clicks arrive already cancelled.
    @EventHandler(priority = EventPriority.HIGH)
    public final void onThrowClick(PlayerInteractEvent event) {
        if (!RightClick.isUse(event) || !weapon.isWeapon(event.getItem())) return;
        if (RightClick.yieldsToBlock(event)) return; // let chests, doors etc. work

        event.setCancelled(true);
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR || AbilityZone.contains(player)) return;
        throwDisc(player, event.getHand());
    }

    /** Removes the weapon from hand and throws it. */
    private void throwDisc(Player player, EquipmentSlot hand) {
        if (!canThrow(player)) return;

        cooldowns.capture(player); // the cooldown starts after the disc has left the hand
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

    /** Returns the disc before the player leaves. Call super if overriding. */
    @Override
    protected void onPlayerQuit(Player player) {
        flights.end(player);
    }

    /** Returns all discs on disable. */
    public void shutdown() {
        flights.endAll();
    }
}
