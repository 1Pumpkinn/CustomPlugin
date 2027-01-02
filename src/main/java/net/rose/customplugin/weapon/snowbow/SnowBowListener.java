package net.rose.customplugin.weapon.snowbow;

import io.papermc.paper.event.entity.EntityKnockbackEvent;
import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.PrimedAbility;
import net.rose.customplugin.api.weapon.WeaponContext;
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
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.persistence.PersistentDataType;

/**
 * <ul>
 *   <li>Passive: arrows apply a harmless powder snow chill.</li>
 *   <li>F: the next arrow traps its target for {@value SnowBow#ICE_SECONDS}s ({@value #ICE_COOLDOWN_MS} ms cooldown).</li>
 * </ul>
 */
public final class SnowBowListener extends AbilityListener<SnowBow> {

    private static final long ICE_COOLDOWN_MS = 60_000;
    /** Below the 140 damage threshold; lasts about 2.5s. */
    private static final int CHILL_FREEZE_TICKS = 100;

    private static final double MOVE_TOLERANCE = 0.01;
    private static final double MOVE_TOLERANCE_SQUARED = MOVE_TOLERANCE * MOVE_TOLERANCE;

    private final IceBlockEffect ice;
    private final PrimedAbility trap;
    private final NamespacedKey snowKey;
    private final NamespacedKey primedKey;

    public SnowBowListener(WeaponContext context, SnowBow bow, IceBlockEffect ice) {
        super(context, bow);
        this.ice = ice;
        this.trap = primedAbility("snow_bow_ice", "Ice Block", ICE_COOLDOWN_MS);
        this.snowKey = key("snow_bow_arrow");
        this.primedKey = key("snow_bow_ice_arrow");
    }

    /** F primes the next arrow. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (trap.prime(player)) player.playSound(player.getLocation(), Sound.ITEM_BUCKET_FILL_POWDER_SNOW, 1f, 1.2f);
    }

    /** Tags arrows, including the primed one. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player shooter)) return;
        if (!weapon.isWeapon(event.getBow())) return;
        if (!(event.getProjectile() instanceof AbstractArrow arrow)) return;
        arrow.getPersistentDataContainer().set(snowKey, PersistentDataType.BYTE, (byte) 1);
        if (!trap.spend(shooter)) return;

        arrow.getPersistentDataContainer().set(primedKey, PersistentDataType.BYTE, (byte) 1);
    }

    /** Only arrows that dealt damage count. */
    @Override
    protected void onArrowHit(Player shooter, LivingEntity victim, AbstractArrow arrow, EntityDamageByEntityEvent event) {
        if (!arrow.getPersistentDataContainer().has(snowKey, PersistentDataType.BYTE)) return;

        chill(victim);

        // one trap per arrow
        if (!arrow.getPersistentDataContainer().has(primedKey, PersistentDataType.BYTE)) return;
        arrow.getPersistentDataContainer().remove(primedKey);
        ice.encase(victim, SnowBow.ICE_SECONDS * 20);
    }

    /** Harmless freeze overlay and slow. */
    private static void chill(LivingEntity victim) {
        int frost = Math.min(CHILL_FREEZE_TICKS, victim.getMaxFreezeTicks() - 1);
        if (victim.getFreezeTicks() < frost) victim.setFreezeTicks(frost); // don't lower a stronger frost
        victim.getWorld().spawnParticle(Particle.SNOWFLAKE, victim.getLocation().add(0, 1.0, 0), 8, 0.3, 0.5, 0.3, 0.02);
    }

    /** No knockback while encased. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onKnockback(EntityKnockbackEvent event) {
        if (event.getEntity() instanceof LivingEntity victim && ice.isEncased(victim)) event.setCancelled(true);
    }

    /** Cancels velocity on trapped players (gravity still works). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVelocity(PlayerVelocityEvent event) {
        if (ice.isEncased(event.getPlayer())) event.setCancelled(true);
    }

    /** Backstop: moves trapped players back without touching their view. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (!ice.isEncased(player)) return;

        Location from = event.getFrom();
        Location to = event.getTo();
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        boolean slid = dx * dx + dz * dz > MOVE_TOLERANCE_SQUARED;
        boolean rose = to.getY() > from.getY() + MOVE_TOLERANCE;
        if (!slid && !rose) return;

        Location locked = to.clone();
        if (slid) {
            locked.setX(from.getX());
            locked.setZ(from.getZ());
        }
        if (rose) locked.setY(from.getY());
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
