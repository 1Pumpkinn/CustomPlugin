package net.rose.customPlugin.weapon.snowbow;

import net.kyori.adventure.bossbar.BossBar;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.PrimedAbility;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.persistence.PersistentDataType;

/**
 * Snow Bow.
 * <ul>
 *   <li>Passive: every arrow from the bow that damages something gives it the powder snow effect for a moment: the
 *       frost overlay and the slowing that comes with it, but never enough to hurt.</li>
 *   <li>Offhand (F): primes the next arrow. The target it hits is trapped in an ice block for
 *       {@value SnowBow#ICE_SECONDS} seconds ({@link IceBlockEffect}): no walking or jumping, but they can still look
 *       around. Spending the arrow starts the {@value #ICE_COOLDOWN_MS} ms cooldown.</li>
 * </ul>
 */
public final class SnowBowListener extends AbilityListener<SnowBow> {

    private static final long ICE_COOLDOWN_MS = 60_000;
    /**
     * Frost overlay held for the passive. Vanilla powder snow hurts only at {@code getMaxFreezeTicks()} (140), so this
     * stays well below it; it thaws by itself, 2 ticks per tick, so it lasts about two and a half seconds.
     */
    private static final int CHILL_FREEZE_TICKS = 100;

    private final IceBlockEffect ice;
    private final PrimedAbility trap;
    private final NamespacedKey snowKey;
    private final NamespacedKey primedKey;

    public SnowBowListener(WeaponContext context, SnowBow bow, IceBlockEffect ice) {
        super(context, bow);
        this.ice = ice;
        this.trap = primedAbility("snow_bow_ice", "Ice Block", BossBar.Color.BLUE, ICE_COOLDOWN_MS);
        this.snowKey = key("snow_bow_arrow");
        this.primedKey = key("snow_bow_ice_arrow");
    }

    /** Offhand key (F) while holding the Snow Bow primes the next arrow. The swap itself is always cancelled. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (trap.prime(player)) player.playSound(player.getLocation(), Sound.ITEM_BUCKET_FILL_POWDER_SNOW, 1f, 1.2f);
    }

    /** Every arrow from the bow is tagged for the passive; the first one after priming is tagged for the ice block as well. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player shooter)) return;
        if (!weapon.isWeapon(event.getBow())) return;
        if (!(event.getProjectile() instanceof AbstractArrow arrow)) return;
        arrow.getPersistentDataContainer().set(snowKey, PersistentDataType.BYTE, (byte) 1);
        if (!trap.spend(shooter)) return;

        arrow.getPersistentDataContainer().set(primedKey, PersistentDataType.BYTE, (byte) 1);
    }

    /** MONITOR, so only an arrow that really damaged a valid target counts. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArrowHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof AbstractArrow arrow)) return;
        if (!(arrow.getShooter() instanceof Player shooter)) return;
        if (!arrow.getPersistentDataContainer().has(snowKey, PersistentDataType.BYTE)) return;
        if (!(event.getEntity() instanceof LivingEntity victim) || !Targets.isValidTarget(shooter, victim)) return;

        chill(victim);

        // One ice block per arrow: unmark it so a piercing or re-hitting arrow does not trap twice.
        if (!arrow.getPersistentDataContainer().has(primedKey, PersistentDataType.BYTE)) return;
        arrow.getPersistentDataContainer().remove(primedKey);
        ice.encase(victim, SnowBow.ICE_SECONDS * 20);
    }

    /** The powder snow effect: a frost overlay (and the slowing vanilla ties to it) that is never allowed to deal damage. */
    private static void chill(LivingEntity victim) {
        int frost = Math.min(CHILL_FREEZE_TICKS, victim.getMaxFreezeTicks() - 1);
        if (victim.getFreezeTicks() < frost) victim.setFreezeTicks(frost); // never lowers a stronger frost
        victim.getWorld().spawnParticle(Particle.SNOWFLAKE, victim.getLocation().add(0, 1.0, 0), 8, 0.3, 0.5, 0.3, 0.02);
    }

    /**
     * No walking or jumping while trapped (looking around and falling are fine): the player is held where they stand.
     * HIGH, after most other movement handlers, and it ignores events that are already cancelled.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (!ice.isEncased(player)) return;

        Location from = event.getFrom();
        Location to = event.getTo();
        boolean moved = to.getX() != from.getX() || to.getZ() != from.getZ() || to.getY() > from.getY();
        if (!moved) return;

        Location locked = to.clone();
        locked.setX(from.getX());
        locked.setZ(from.getZ());
        if (to.getY() > from.getY()) locked.setY(from.getY());
        event.setTo(locked);
    }

    @Override
    protected void onPlayerDeath(Player player) {
        ice.forget(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        ice.forget(player);
    }
}
