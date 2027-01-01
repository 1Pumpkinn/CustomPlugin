package net.rose.customplugin.weapon.queenbeecrossbow;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.WeaponContext;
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
 * <ul>
 *   <li>Passive: arrows have a {@value #POISON_CHANCE_PERCENT}% chance of Poison I for 5s.</li>
 *   <li>F: fires 5 homing stingers ({@link StingerSwarm}), a quarter of a heart each.</li>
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
        if (onCooldown(player, SWARM_ID)) return; // boss bar shows time left
        swarm.launch(player);
        startCooldown(player, SWARM_ID, "Stinger Swarm", SWARM_COOLDOWN_MS);
    }

    /** Tags arrows from this crossbow. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        if (!weapon.isWeapon(event.getBow())) return;
        if (!(event.getProjectile() instanceof AbstractArrow arrow)) return;
        arrow.getPersistentDataContainer().set(poisonKey, PersistentDataType.BYTE, (byte) 1);
    }

    /** One roll per arrow that dealt damage. */
    @Override
    protected void onArrowHit(Player shooter, LivingEntity victim, AbstractArrow arrow, EntityDamageByEntityEvent event) {
        if (!arrow.getPersistentDataContainer().has(poisonKey, PersistentDataType.BYTE)) return;

        arrow.getPersistentDataContainer().remove(poisonKey);
        if (ThreadLocalRandom.current().nextInt(100) >= POISON_CHANCE_PERCENT) return;
        victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON, POISON_TICKS, 0));
    }
}
