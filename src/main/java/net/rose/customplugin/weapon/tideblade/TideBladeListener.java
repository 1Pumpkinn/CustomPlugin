package net.rose.customplugin.weapon.tideblade;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.PrimedAbility;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.target.Targets;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class TideBladeListener extends AbilityListener<TideBlade> {

    private static final int DROWN_DURATION_TICKS = 160;     // 8s total
    private static final int AIR_DRAIN_TICKS = 60;           // air drains over 3s
    private static final int DROWN_DAMAGE_INTERVAL = 20;     // then damage every second
    private static final double DROWN_DAMAGE = 1.5;          // 5 hits = 7.5 HP
    private static final long DROWN_COOLDOWN_MS = 30_000;

    private final PrimedAbility drown;

    private final Map<UUID, BukkitTask> drowning = new HashMap<>();

    public TideBladeListener(WeaponContext context, TideBlade tideBlade) {
        super(context, tideBlade);
        this.drown = primedAbility("drown", "Drown", DROWN_COOLDOWN_MS);
    }

    /** F arms Drown. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (drown.prime(player)) player.playSound(player.getLocation(), Sound.ENTITY_GENERIC_SPLASH, 1f, 0.8f);
    }

    /** Next hit starts drowning. */
    @Override
    protected void onMeleeHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event) {
        if (!drown.isPrimed(attacker)) return;

        drown.spend(attacker);
        startDrowning(attacker, victim);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        stopDrowning(player);
    }

    private void startDrowning(Player attacker, LivingEntity victim) {
        stopDrowning(victim);

        BukkitTask task = new BukkitRunnable() {
            private int ticks = 0;

            @Override
            public void run() {
                if (Targets.isGone(victim) || ticks >= DROWN_DURATION_TICKS) {
                    stopDrowning(victim);
                    return;
                }

                // drain air, then hold empty
                int max = victim.getMaximumAir();
                victim.setRemainingAir(Math.max(0, max - (max * ticks / AIR_DRAIN_TICKS)));

                if (ticks >= AIR_DRAIN_TICKS && (ticks - AIR_DRAIN_TICKS) % DROWN_DAMAGE_INTERVAL == 0) {
                    // credits the kill to the attacker
                    // DROWN plays its own hurt sound
                    markDeath(victim, attacker);
                    TrueDamage.of(DROWN_DAMAGE).attacker(attacker).type(DamageType.DROWN).apply(victim);
                }

                if (ticks % 4 == 0) {
                    victim.getWorld().spawnParticle(Particle.BUBBLE,
                            victim.getEyeLocation(), 4, 0.25, 0.15, 0.25, 0.02);
                }
                ticks++;
            }
        }.runTaskTimer(plugin, 0L, 1L);

        drowning.put(victim.getUniqueId(), task);
    }

    private void stopDrowning(LivingEntity victim) {
        BukkitTask task = drowning.remove(victim.getUniqueId());
        if (task == null) return;
        task.cancel();
        if (!Targets.isGone(victim)) {
            victim.setRemainingAir(victim.getMaximumAir());
        }
    }
}
