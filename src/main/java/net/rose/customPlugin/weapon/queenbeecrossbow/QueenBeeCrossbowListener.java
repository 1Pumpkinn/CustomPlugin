package net.rose.customPlugin.weapon.queenbeecrossbow;

import net.kyori.adventure.bossbar.BossBar;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Queen Bee Crossbow.
 * <ul>
 *   <li>Passive: an arrow from the crossbow has a {@value #POISON_CHANCE_PERCENT}% chance to inflict Poison I for 5 seconds.</li>
 *   <li>Offhand (F): shoots 5 homing stingers ({@link StingerSwarm}) that deal half a heart each.</li>
 * </ul>
 */
public final class QueenBeeCrossbowListener extends AbilityListener<QueenBeeCrossbow> {

    public static final long SWARM_COOLDOWN_MS = 20_000;
    private static final String SWARM_ID = "queen_bee_swarm";
    private static final int POISON_CHANCE_PERCENT = 5;
    private static final int POISON_TICKS = 5 * 20;

    private final StingerSwarm swarm;
    private final NamespacedKey poisonKey = key("queen_bee_arrow");

    public QueenBeeCrossbowListener(WeaponContext context, QueenBeeCrossbow weapon, StingerSwarm swarm) {
        super(context, weapon);
        this.swarm = swarm;
    }

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (!ready(player, SWARM_ID)) return; // the boss bar already shows the time left
        swarm.launch(player);
        startCooldown(player, SWARM_ID, "Stinger Swarm", BossBar.Color.YELLOW, SWARM_COOLDOWN_MS);
    }

    /** Arrows shot from the crossbow are tagged, so the passive knows them when they land. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        if (!weapon.isWeapon(event.getBow())) return;
        if (!(event.getProjectile() instanceof AbstractArrow arrow)) return;
        arrow.getPersistentDataContainer().set(poisonKey, PersistentDataType.BYTE, (byte) 1);
    }

    /** MONITOR, so only an arrow that really damaged the target rolls. One roll per arrow. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArrowHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof AbstractArrow arrow)) return;
        if (!arrow.getPersistentDataContainer().has(poisonKey, PersistentDataType.BYTE)) return;
        if (!(arrow.getShooter() instanceof Player shooter)) return;
        if (!(event.getEntity() instanceof LivingEntity victim) || !Targets.isValidTarget(shooter, victim)) return;

        arrow.getPersistentDataContainer().remove(poisonKey);
        if (ThreadLocalRandom.current().nextInt(100) >= POISON_CHANCE_PERCENT) return;
        victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON, POISON_TICKS, 0));
    }
}
