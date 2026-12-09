package net.rose.customPlugin.weapon.crimsondaggers;

import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.Bukkit;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Bleeding: true damage once a second for a few seconds. Hitting an already bleeding target refreshes the bleed
 * instead of stacking it. One task per bleeding entity; it ends when the bleed runs out, the victim is gone, or the
 * one who caused it leaves.
 */
public final class BleedEffect {

    private static final int TICKS_BETWEEN = 20;
    private static final int PULSES = 6;
    private static final double DAMAGE_PER_PULSE = 1.0; // half a heart, 3 hearts over the 6 pulses
    private static final Particle.DustOptions BLOOD = new Particle.DustOptions(org.bukkit.Color.fromRGB(0x8A0303), 1.2f);

    private final JavaPlugin plugin;
    private final DeathMessages deaths;
    private final CrimsonDaggers weapon;
    /** victim -> running bleed. Entries are removed when the task ends (see {@link #stop}). */
    private final Map<UUID, Bleed> bleeding = new HashMap<>();

    private static final class Bleed {
        final UUID attacker;
        int pulsesLeft = PULSES;
        BukkitRunnable task;

        Bleed(UUID attacker) {
            this.attacker = attacker;
        }
    }

    public BleedEffect(JavaPlugin plugin, DeathMessages deaths, CrimsonDaggers weapon) {
        this.plugin = plugin;
        this.deaths = deaths;
        this.weapon = weapon;
    }

    public void start(Player attacker, LivingEntity victim) {
        UUID id = victim.getUniqueId();
        Bleed existing = bleeding.get(id);
        if (existing != null) { // refresh: back to a full bleed, and the new attacker gets the credit
            stop(id);
        }

        Bleed bleed = new Bleed(attacker.getUniqueId());
        bleeding.put(id, bleed);

        Location at = victim.getLocation().add(0, victim.getHeight() * 0.6, 0);
        victim.getWorld().playSound(at, Sound.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 0.8f, 1.7f);
        victim.getWorld().playSound(at, Sound.BLOCK_HONEY_BLOCK_SLIDE, SoundCategory.PLAYERS, 0.8f, 0.6f);
        spawnBlood(victim, 18);

        bleed.task = new BukkitRunnable() {
            @Override
            public void run() {
                Player owner = Bukkit.getPlayer(bleed.attacker);
                if (owner == null || !owner.isOnline() || Targets.isGone(victim) || bleed.pulsesLeft-- <= 0) {
                    stop(id);
                    return;
                }
                pulse(owner, victim);
            }
        };
        bleed.task.runTaskTimer(plugin, TICKS_BETWEEN, TICKS_BETWEEN);
    }

    public boolean isBleeding(LivingEntity entity) {
        return bleeding.containsKey(entity.getUniqueId());
    }

    /** One tick of damage. It must not eat into the victim's hit cooldown, or the bleed would weaken their next hit. */
    private void pulse(Player owner, LivingEntity victim) {
        int noDamageTicks = victim.getNoDamageTicks();
        double lastDamage = victim.getLastDamage();

        deaths.mark(victim, owner, weapon.key().getKey());
        TrueDamage.of(DAMAGE_PER_PULSE).attacker(owner).type(DamageType.MAGIC).apply(victim);

        if (!victim.isDead()) {
            victim.setNoDamageTicks(noDamageTicks);
            victim.setLastDamage(lastDamage);
            spawnBlood(victim, 8);
        }
    }

    private static void spawnBlood(LivingEntity victim, int count) {
        Location at = victim.getLocation().add(0, victim.getHeight() * 0.6, 0);
        victim.getWorld().spawnParticle(Particle.DUST, at, count, 0.25, 0.35, 0.25, 0.0, BLOOD);
        victim.getWorld().spawnParticle(Particle.BLOCK, at, count / 2, 0.2, 0.3, 0.2, 0.0,
                org.bukkit.Material.REDSTONE_BLOCK.createBlockData());
    }

    private void stop(UUID victim) {
        Bleed bleed = bleeding.remove(victim);
        if (bleed != null && bleed.task != null) bleed.task.cancel();
    }

    /** The player left: their bleeds end with them (no task keeps a reference to an offline attacker). */
    public void forget(Player attacker) {
        for (Iterator<Map.Entry<UUID, Bleed>> it = bleeding.entrySet().iterator(); it.hasNext(); ) {
            Bleed bleed = it.next().getValue();
            if (!bleed.attacker.equals(attacker.getUniqueId())) continue;
            if (bleed.task != null) bleed.task.cancel();
            it.remove();
        }
    }

    public void removeAll() {
        for (Bleed bleed : bleeding.values()) {
            if (bleed.task != null) bleed.task.cancel();
        }
        bleeding.clear();
    }
}
