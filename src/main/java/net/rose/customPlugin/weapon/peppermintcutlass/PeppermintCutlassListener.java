package net.rose.customPlugin.weapon.peppermintcutlass;

import net.kyori.adventure.bossbar.BossBar;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.target.Targets;
import net.rose.customPlugin.spawn.AbilityZone;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Peppermint Cutlass.
 * <ul>
 *   <li>Offhand (F): Sugar Rush, Speed II and Regeneration II for 5 seconds on you.</li>
 *   <li>Passive: a melee hit chills the target with Slowness I for 3 seconds.</li>
 * </ul>
 */
public final class PeppermintCutlassListener extends AbilityListener<PeppermintCutlass> {

    private static final String RUSH_ID = "sugar_rush";
    private static final long RUSH_COOLDOWN_MS = 25_000;
    private static final int RUSH_TICKS = 5 * 20;
    private static final int RUSH_SPEED_AMPLIFIER = 1;       // Speed II
    private static final int RUSH_REGENERATION_AMPLIFIER = 1; // Regeneration II

    private static final int CHILL_TICKS = 3 * 20;
    private static final int CHILL_AMPLIFIER = 0;            // Slowness I

    public PeppermintCutlassListener(WeaponContext context, PeppermintCutlass weapon) {
        super(context, weapon);
    }

    /** F with the cutlass in hand. The swap is already cancelled by the base class. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (!ready(player, RUSH_ID)) return; // the boss bar already shows the time left

        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, RUSH_TICKS, RUSH_SPEED_AMPLIFIER, false, true, true));
        player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, RUSH_TICKS, RUSH_REGENERATION_AMPLIFIER, false, true, true));

        startCooldown(player, RUSH_ID, "Sugar Rush", BossBar.Color.RED, RUSH_COOLDOWN_MS);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_BURP, 0.7f, 1.6f);
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.5f);
        player.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, player.getLocation().add(0, 1, 0), 20, 0.4, 0.6, 0.4, 0.1);
    }

    /** Passive: MONITOR, so only a hit that really landed chills. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!weapon.isWeapon(attacker.getInventory().getItemInMainHand())) return;
        if (limitDisabled(attacker, EquipmentSlot.HAND)) return;
        if (!Targets.isValidTarget(attacker, event.getEntity())) return;
        if (AbilityZone.blocks(attacker, event.getEntity())) return;

        LivingEntity victim = (LivingEntity) event.getEntity();
        victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, CHILL_TICKS, CHILL_AMPLIFIER, false, true, true));
    }
}
