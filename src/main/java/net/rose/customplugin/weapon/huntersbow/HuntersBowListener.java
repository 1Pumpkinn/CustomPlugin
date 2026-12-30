package net.rose.customplugin.weapon.huntersbow;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.glow.GlowSource;
import net.rose.customplugin.api.glow.GlowTeams;
import net.rose.customplugin.api.target.Targets;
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
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/**
 * Highlight = yellow glow visible through walls.
 * <ul>
 *   <li>Passive: arrow hits highlight for 10s.</li>
 *   <li>F: highlights everything within {@value #PULSE_RANGE} blocks for 5s; within {@value #CLOSE_RANGE} also
 *       deals 1 heart.</li>
 * </ul>
 */
public final class HuntersBowListener extends AbilityListener<HuntersBow> {

    private static final int HIT_HIGHLIGHT_TICKS = 200;       // 10s
    private static final double PULSE_RANGE = 15.0;           // highlight radius
    private static final double CLOSE_RANGE = 5.0;            // damage radius
    private static final int PULSE_HIGHLIGHT_TICKS = 100;     // 5s
    private static final double PULSE_DAMAGE = 2.0;           // 1 heart

    private static final long PULSE_COOLDOWN_MS = 30_000;
    private static final String PULSE_ID = "hunters_pulse";

    private final NamespacedKey arrowKey = key("hunters_arrow");
    private final GlowTeams glowTeams;

    public HuntersBowListener(WeaponContext context, HuntersBow weapon) {
        super(context, weapon);
        this.glowTeams = context.glow();
    }

    /** F highlights nearby targets and damages close ones. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        pulseHighlight(player);
    }

    /** Tags arrows from this bow. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        if (!weapon.isWeapon(event.getBow())) return;
        if (!(event.getProjectile() instanceof AbstractArrow arrow)) return;

        arrow.getPersistentDataContainer().set(arrowKey, PersistentDataType.BYTE, (byte) 1);
    }

    /** Only arrows that actually dealt damage count. */
    @Override
    protected void onArrowHit(Player shooter, LivingEntity victim, AbstractArrow arrow, EntityDamageByEntityEvent event) {
        if (!arrow.getPersistentDataContainer().has(arrowKey, PersistentDataType.BYTE)) return;

        showHunterGlow(victim, HIT_HIGHLIGHT_TICKS);
        shooter.playSound(shooter.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 0.7f);
    }

    private void pulseHighlight(Player player) {
        if (cooldowns.isOnCooldown(player, PULSE_ID)) return; // boss bar shows time left

        List<LivingEntity> nearby = player.getWorld().getNearbyLivingEntities(player.getLocation(), PULSE_RANGE).stream()
                .filter(other -> Targets.canTarget(player, other))
                .toList();
        if (nearby.isEmpty()) {
            return;
        }

        for (LivingEntity other : nearby) {
            showHunterGlow(other, PULSE_HIGHLIGHT_TICKS);
            if (other.getLocation().distanceSquared(player.getLocation()) <= CLOSE_RANGE * CLOSE_RANGE) {
                TrueDamage.apply(other, PULSE_DAMAGE, player);
            }
        }

        cooldowns.start(player, PULSE_ID, "Hunter's Sight", PULSE_COOLDOWN_MS);
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1f, 1.8f);
        player.getWorld().spawnParticle(Particle.CRIT, player.getLocation().add(0, 1, 0), 20, 0.4, 0.5, 0.4, 0.2);
    }

    /** Yellow glow; never shortens a longer one. */
    private void showHunterGlow(LivingEntity target, int ticks) {
        glowTeams.showGlow(target, GlowSource.HUNTERS_BOW, ticks);
    }
}
