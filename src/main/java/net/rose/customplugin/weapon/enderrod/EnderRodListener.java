package net.rose.customplugin.weapon.enderrod;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.PrimedAbility;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.Sound;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerFishEvent;

/**
 * F primes the rod. The next cast that hits or reels in a player or mob swaps places and starts the cooldown.
 * Hitting a block keeps the prime.
 */
public final class EnderRodListener extends AbilityListener<EnderRod> {

    private static final long SWAP_COOLDOWN_MS = 8_000;

    private final EnderHooks hooks;
    private final PrimedAbility swap;

    public EnderRodListener(WeaponContext context, EnderRod rod, EnderHooks hooks) {
        super(context, rod);
        this.hooks = hooks;
        this.swap = primedAbility("ender_rod", "Ender Rod", SWAP_COOLDOWN_MS);
    }

    /** F primes the next bobber; right-click casts as normal. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (swap.prime(player)) {
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.6f, 1.6f);
        }
    }

    /** Swap as soon as the bobber hits. */
    @EventHandler(ignoreCancelled = true)
    public void onHit(ProjectileHitEvent event) {
        Projectile projectile = event.getEntity();
        if (!(projectile instanceof FishHook hook) || !(projectile.getShooter() instanceof Player player)) return;
        if (!(event.getHitEntity() instanceof LivingEntity victim)) return;
        if (!swap.isPrimed(player) || !holdingRod(player)) return;

        if (trySwap(player, victim)) {
            hook.remove();
            event.setCancelled(true); // no vanilla hooking
        }
    }

    /** Swap when reeling in a hooked target. */
    @EventHandler(ignoreCancelled = true)
    public void onReel(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_ENTITY) return;
        if (!(event.getCaught() instanceof LivingEntity victim)) return;
        Player player = event.getPlayer();
        if (!swap.isPrimed(player) || !holdingRod(player)) return;

        if (trySwap(player, victim)) {
            event.setCancelled(true); // no vanilla pull
            event.getHook().remove();
        }
    }

    /** Uses the prime, restoring it if the swap fails. */
    private boolean trySwap(Player player, LivingEntity victim) {
        if (AbilityZone.contains(player) || !swap.disarm(player)) return false;
        if (hooks.swap(player, victim)) {
            swap.startCooldown(player);
            return true;
        }
        swap.rearm(player);
        return false;
    }

    private boolean holdingRod(Player player) {
        return weapon.isWeapon(player.getInventory().getItemInMainHand())
                || weapon.isWeapon(player.getInventory().getItemInOffHand());
    }
}
