package net.rose.customplugin.weapon.hat;

import net.rose.customplugin.api.weapon.HeldWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.weapon.disc.ThrownDiscListener;
import net.rose.customplugin.weapon.disc.ZeusDiscFlight;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.function.Consumer;

public final class HatListener extends ThrownDiscListener<Hat> {

    /** How fast the thrown hat flies compared to the Zeus Disc (1.0). Lower is slower. */
    private static final double FLIGHT_SPEED_SCALE = 0.6;

    private static final long PAD_COOLDOWN_MS = 20_000;
    private static final long RAZOR_COOLDOWN_MS = 25_000;
    private static final long RAZOR_MISS_COOLDOWN_MS = 8_000; // shorter when the razor hat hits nobody

    private static final String PAD_ID = "hat_bounce";
    private static final String RAZOR_ID = "hat_razor";

    private final HatEffects effects;

    public HatListener(WeaponContext context, Hat hat, HatEffects effects) {
        super(context, hat);
        this.effects = effects;
    }

    /** Offhand key (F) while holding the Hat: throw the bounce hat, or the razor hat when crouching. The swap is always cancelled. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        throwHat(player);
    }

    private void throwHat(Player player) {
        if (effects.hasThrown(player)) return; // only one hat out at a time
        if (player.isSneaking()) {
            throwRazor(player);
        } else {
            throwPad(player);
        }
    }

    @Override
    protected boolean canThrow(Player player) {
        return super.canThrow(player) && !effects.hasThrown(player); // one hat out at a time
    }

    @Override
    protected ZeusDiscFlight launch(Player player, HeldWeapon held, boolean primed, Consumer<ZeusDiscFlight> onEnd) {
        return ZeusDiscFlight.launch(plugin, null, deaths, onEnd,
                player, held.item(), held.slot(), false, weapon.key().getKey(), true, FLIGHT_SPEED_SCALE, null);
    }

    private void throwPad(Player player) {
        if (cooldowns.isOnCooldown(player, PAD_ID)) return; // boss bar already shows the time left
        HeldWeapon taken = HeldWeapon.take(player, EquipmentSlot.HAND, weapon);
        if (taken == null) return;
        try {
            effects.throwPad(player, taken.item(), taken.slot());
        } catch (Throwable t) {
            taken.restoreAfterFailure(player, plugin, t);
            return;
        }
        cooldowns.start(player, PAD_ID, "Bounce Hat", PAD_COOLDOWN_MS);
    }

    private void throwRazor(Player player) {
        if (cooldowns.isOnCooldown(player, RAZOR_ID)) return;
        HeldWeapon taken = HeldWeapon.take(player, EquipmentSlot.HAND, weapon);
        if (taken == null) return;
        try {
            effects.throwRazor(player, taken.item(), taken.slot(), () ->
                    cooldowns.start(player, RAZOR_ID, "Razor Hat", RAZOR_MISS_COOLDOWN_MS));
        } catch (Throwable t) {
            taken.restoreAfterFailure(player, plugin, t);
            return;
        }
        cooldowns.start(player, RAZOR_ID, "Razor Hat", RAZOR_COOLDOWN_MS);
    }

    /** Whoever the bounce hat launched takes no fall damage when they come back down. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFall(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL) return;
        if (event.getEntity() instanceof LivingEntity living && effects.consumeFallImmunity(living)) {
            event.setCancelled(true);
        }
    }

    @Override
    protected void onPlayerDeath(Player player) {
        effects.cancelAndDrop(player); // the hat is not in the inventory, so it drops where it is
    }

    @Override
    protected void onPlayerQuit(Player player) {
        super.onPlayerQuit(player);
        effects.cancel(player);
    }
}
