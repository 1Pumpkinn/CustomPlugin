package net.rose.customPlugin.listener;

import net.rose.customPlugin.api.cooldown.CooldownBars;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Player;
import org.bukkit.entity.Trident;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.ProjectileHitEvent;

/**
 * Bow boost cooldown: after hitting yourself with your own arrow (bow or crossbow), your own arrows pass through you
 * for 10 seconds, so they deal no damage and no knockback. Other people's arrows still hit as usual.
 */
public final class BowBoostListener implements Listener {

    private static final String BOOST_ID = "bow_boost";
    private static final long BOOST_COOLDOWN_MS = 10_000;

    private final CooldownBars cooldowns;

    public BowBoostListener(CooldownBars cooldowns) {
        this.cooldowns = cooldowns;
    }

    /** LOWEST, so a hit that is going to pass through is cancelled before weapons react to it. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onHit(ProjectileHitEvent event) {
        if (!(event.getHitEntity() instanceof Player player) || !isOwnArrow(event.getEntity(), player)) return;
        if (cooldowns.isOnCooldown(player, BOOST_ID)) event.setCancelled(true);
    }

    /** MONITOR, so only a self-hit that really landed starts the cooldown. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSelfDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player player) || !isOwnArrow(event.getDamager(), player)) return;
        cooldowns.start(player, BOOST_ID, "Bow Boost", BOOST_COOLDOWN_MS);
    }

    private static boolean isOwnArrow(Object projectile, Player player) {
        return projectile instanceof AbstractArrow arrow && !(arrow instanceof Trident)
                && arrow.getShooter() instanceof Player shooter
                && shooter.getUniqueId().equals(player.getUniqueId());
    }
}
