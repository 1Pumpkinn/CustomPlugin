package net.rose.customPlugin.weapon.frostspear;

import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.Attribute;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.block.data.BlockData;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Freezing (frost overlay, slowness, periodic freeze damage) and stun (can't walk or jump, everything else works).
 * Works on players and mobs; a stunned mob has its AI switched off for the duration.
 */
public final class FrostEffects {

    private static final double FREEZE_DAMAGE = 1.0;      // per pulse, ignores armor
    private static final int FREEZE_FIRST_PULSE = 15;     // after the hit's own invulnerability frames
    private static final int FREEZE_PULSE_INTERVAL = 20;  // then once per second
    private static final int FREEZE_SLOWNESS_AMPLIFIER = 1;

    private static final BlockData ICE = Material.ICE.createBlockData();

    private final JavaPlugin plugin;
    private final NamespacedKey speedLockKey;
    private final NamespacedKey jumpLockKey;
    private final NamespacedKey knockbackKey;
    private final DeathMessages deaths;
    private final String deathKey;
    private final Map<UUID, BukkitTask> freezing = new HashMap<>();
    /** Game tick (see {@link Bukkit#getCurrentTick()}) at which each stun ends. */
    private final Map<UUID, Integer> stunnedUntil = new HashMap<>();
    private final Set<UUID> harmlessFreeze = new HashSet<>();

    /** True while our own freeze damage is being dealt, so listeners can tell it apart from a real stab. */
    private boolean applyingDamage = false;

    public FrostEffects(JavaPlugin plugin, DeathMessages deaths, String deathKey) {
        this.plugin = plugin;
        this.deaths = deaths;
        this.deathKey = deathKey;
        this.speedLockKey = new NamespacedKey(plugin, "frost_stun_speed");
        this.jumpLockKey = new NamespacedKey(plugin, "frost_stun_jump");
        this.knockbackKey = new NamespacedKey(plugin, "frost_stun_knockback");
    }

    /** Whether the damage event currently being handled is the freeze's own damage pulse. */
    public boolean isApplyingDamage() {
        return applyingDamage;
    }

    /** Whether the entity is under a chill (frost overlay and slowness only), so any freeze damage on it should be cancelled. */
    public boolean isHarmlessFreeze(LivingEntity player) {
        return harmlessFreeze.contains(player.getUniqueId());
    }

    public void stun(LivingEntity victim, int ticks) {
        // Kills any sprint or slide. Done before the stun is recorded, so the listener lets this velocity through.
        victim.setVelocity(new Vector(0, Math.min(0, victim.getVelocity().getY()), 0));

        int tick = Bukkit.getCurrentTick();
        stunnedUntil.values().removeIf(until -> until < tick - 20); // entities never asked about again
        stunnedUntil.put(victim.getUniqueId(), tick + ticks);
        lock(victim, Attribute.MOVEMENT_SPEED, speedLockKey);
        lock(victim, Attribute.JUMP_STRENGTH, jumpLockKey);
        AttributeInstance knockback = victim.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (knockback != null && knockback.getModifier(knockbackKey) == null) {
            knockback.addTransientModifier(new AttributeModifier(knockbackKey, 1.0,
                    AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.ANY));
        }
        // No AI for mobs: they can't walk, target or attack. Gravity and knockback still work.
        if (victim instanceof Mob mob) mob.setAware(false);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            // A newer stun may have extended it; only the last one releases.
            // isStunned goes first: it also drops the expired entry, even for a mob that has since died.
            if (!isStunned(victim)) release(victim);
        }, ticks + 1L);
    }

    private static void lock(LivingEntity victim, Attribute attribute, NamespacedKey key) {
        AttributeInstance instance = victim.getAttribute(attribute);
        if (instance == null || instance.getModifier(key) != null) return;
        instance.addTransientModifier(new AttributeModifier(key, -1.0,
                AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
    }

    private void release(LivingEntity victim) {
        AttributeInstance speed = victim.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(speedLockKey);
        AttributeInstance jump = victim.getAttribute(Attribute.JUMP_STRENGTH);
        if (jump != null) jump.removeModifier(jumpLockKey);
        AttributeInstance knockback = victim.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (knockback != null) knockback.removeModifier(knockbackKey);
        if (victim instanceof Mob mob && mob.isValid()) mob.setAware(true);
    }

    public boolean isStunned(LivingEntity player) {
        Integer until = stunnedUntil.get(player.getUniqueId());
        if (until == null) return false;
        if (until <= Bukkit.getCurrentTick()) {
            stunnedUntil.remove(player.getUniqueId());
            return false;
        }
        return true;
    }

    /**
     * Freezes the victim: the frost overlay is held at max every tick, they are slowed, and they
     * take {@link #FREEZE_DAMAGE} (freeze damage, credited to the attacker) once per second.
     * Re-freezing a frozen player restarts the timer.
     */
    public void freeze(Player attacker, LivingEntity victim, int durationTicks) {
        startFreeze(attacker, victim, durationTicks, true);
    }

    /**
     * Chills the victim: the frost overlay is held at max every tick and they are slowed, but they
     * take no freeze damage at all (neither ours nor vanilla's). Re-chilling restarts the timer.
     */
    public void chill(LivingEntity victim, int durationTicks) {
        startFreeze(null, victim, durationTicks, false);
    }

    private void startFreeze(Player attacker, LivingEntity victim, int durationTicks, boolean damaging) {
        stopFreeze(victim);

        if (!damaging) harmlessFreeze.add(victim.getUniqueId());

        victim.addPotionEffect(new PotionEffect(
                PotionEffectType.SLOWNESS, durationTicks, FREEZE_SLOWNESS_AMPLIFIER, false, true, true));

        BukkitTask task = new BukkitRunnable() {
            private int ticks = 0;

            @Override
            public void run() {
                if (Targets.isGone(victim) || ticks >= durationTicks) {
                    stopFreeze(victim);
                    return;
                }

                // Vanilla thaws a few ticks at a time when you're not in powder snow, so keep it full.
                victim.setFreezeTicks(victim.getMaxFreezeTicks());

                if (damaging && ticks >= FREEZE_FIRST_PULSE && (ticks - FREEZE_FIRST_PULSE) % FREEZE_PULSE_INTERVAL == 0) {
                    applyingDamage = true;
                    try {
                        deaths.mark(victim, attacker, deathKey);
                        TrueDamage.of(FREEZE_DAMAGE).attacker(attacker).type(DamageType.FREEZE).apply(victim);
                    } finally {
                        applyingDamage = false;
                    }
                }

                if (ticks % 2 == 0) {
                    var at = victim.getLocation().add(0, 1.0, 0);
                    victim.getWorld().spawnParticle(Particle.SNOWFLAKE, at, 6, 0.3, 0.5, 0.3, 0.02);
                    victim.getWorld().spawnParticle(Particle.BLOCK, at, 4, 0.3, 0.6, 0.3, 0.0, ICE);
                }
                ticks++;
            }
        }.runTaskTimer(plugin, 0L, 1L);

        freezing.put(victim.getUniqueId(), task);
    }

    private void stopFreeze(LivingEntity victim) {
        harmlessFreeze.remove(victim.getUniqueId());
        BukkitTask task = freezing.remove(victim.getUniqueId());
        if (task == null) return;
        task.cancel();
        if (victim.isValid()) victim.setFreezeTicks(0);
    }

    /** Clears all frost state for a player (e.g. on quit). */
    public void clear(Player player) {
        stopFreeze(player);
        stunnedUntil.remove(player.getUniqueId());
        release(player);
    }

    /** Stops every freeze; call from onDisable. */
    public void shutdown() {
        for (UUID id : new ArrayList<>(freezing.keySet())) {
            if (Bukkit.getEntity(id) instanceof LivingEntity living) stopFreeze(living);
        }
        for (UUID id : new ArrayList<>(stunnedUntil.keySet())) {
            if (Bukkit.getEntity(id) instanceof LivingEntity living) release(living);
        }
        freezing.values().forEach(BukkitTask::cancel);
        freezing.clear();
        harmlessFreeze.clear();
        stunnedUntil.clear();
    }
}
