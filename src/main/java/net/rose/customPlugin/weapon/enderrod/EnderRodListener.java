package net.rose.customPlugin.weapon.enderrod;

import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.PrimedAbility;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.spawn.AbilityZone;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Sound;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerFishEvent;

/**
 * Ender Rod: F primes the rod. While primed, your next normal fishing-line cast (right-click) swaps places with the
 * player or mob the bobber hits, or with whatever it is hooked onto when you reel it in. The swap spends the prime and
 * starts the cooldown. A cast that only hits the ground or a wall keeps the prime for the next one.
 */
public final class EnderRodListener extends AbilityListener<EnderRod> {

    private static final long SWAP_COOLDOWN_MS = 8_000;

    private final EnderHooks hooks;
    private final PrimedAbility swap;

    public EnderRodListener(WeaponContext context, EnderRod rod, EnderHooks hooks) {
        super(context, rod);
        this.hooks = hooks;
        this.swap = primedAbility("ender_rod", "Ender Rod", BossBar.Color.PURPLE, SWAP_COOLDOWN_MS);
    }

    /** F with the rod primes the next bobber. Right-click is left to vanilla: it casts a normal fishing line. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (swap.prime(player)) {
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.6f, 1.6f);
        }
    }

    /** The primed bobber hit a player or mob: swap with it right away. */
    @EventHandler(ignoreCancelled = true)
    public void onHit(ProjectileHitEvent event) {
        Projectile projectile = event.getEntity();
        if (!(projectile instanceof FishHook hook) || !(projectile.getShooter() instanceof Player player)) return;
        if (!(event.getHitEntity() instanceof LivingEntity victim)) return;
        if (!swap.isPrimed(player) || !holdingRod(player)) return;

        if (trySwap(player, victim)) {
            hook.remove();
            event.setCancelled(true); // no vanilla hooking: the swap is the whole effect
        }
    }

    /** Reeling in a primed bobber that is hooked onto a player or mob swaps with whatever it is hooked on. */
    @EventHandler(ignoreCancelled = true)
    public void onReel(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_ENTITY) return;
        if (!(event.getCaught() instanceof LivingEntity victim)) return;
        Player player = event.getPlayer();
        if (!swap.isPrimed(player) || !holdingRod(player)) return;

        if (trySwap(player, victim)) {
            event.setCancelled(true); // no vanilla pull towards the player
            event.getHook().remove();
        }
    }

    /** Spends the prime for the swap; if the swap could not happen the prime is put back. */
    private boolean trySwap(Player player, LivingEntity victim) {
        if (AbilityZone.contains(player) || !swap.consume(player)) return false;
        if (hooks.swap(player, victim)) {
            swap.startCooldown(player);
            return true;
        }
        swap.restore(player);
        return false;
    }

    private boolean holdingRod(Player player) {
        return weapon.isWeapon(player.getInventory().getItemInMainHand())
                || weapon.isWeapon(player.getInventory().getItemInOffHand());
    }
}
