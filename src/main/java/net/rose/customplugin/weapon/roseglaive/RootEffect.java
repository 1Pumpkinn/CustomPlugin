package net.rose.customPlugin.weapon.roseglaive;

import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Roots a player or mob in the ground: Slowness VII (movement speed down to zero), jumping locked and knockback
 * resisted, with thorns showing at their feet. Works on players and mobs. A rooted entity is immune to being rooted
 * again for a few seconds after it breaks free, so the passive can't chain-lock someone.
 */
public final class RootEffect {

    private static final int SLOW_AMPLIFIER = 6; // Slowness VII: movement speed multiplied by 0
    private static final int IMMUNITY_TICKS = 100; // 5s after the root ends

    private static final Particle.DustOptions THORN_RED = new Particle.DustOptions(Color.fromRGB(0xA3, 0x16, 0x2D), 1.1f);
    private static final BlockData THORN_BLOCK = Material.CRIMSON_ROOTS.createBlockData();

    private final JavaPlugin plugin;
    private final NamespacedKey jumpLockKey;
    private final NamespacedKey knockbackKey;
    private final Map<UUID, BukkitTask> rooted = new HashMap<>();
    /** Game tick ({@link Bukkit#getCurrentTick()}) until which each entity can't be rooted again. */
    private final Map<UUID, Integer> immuneUntil = new HashMap<>();

    public RootEffect(JavaPlugin plugin) {
        this.plugin = plugin;
        this.jumpLockKey = new NamespacedKey(plugin, "rose_glaive_root_jump");
        this.knockbackKey = new NamespacedKey(plugin, "rose_glaive_root_knockback");
    }

    public boolean isRooted(LivingEntity entity) {
        return rooted.containsKey(entity.getUniqueId());
    }

    /** Whether the entity is rooted now or still recovering from a root, so it can't be rooted. */
    public boolean isImmune(LivingEntity entity) {
        if (isRooted(entity)) return true;
        Integer until = immuneUntil.get(entity.getUniqueId());
        if (until == null) return false;
        if (until <= Bukkit.getCurrentTick()) {
            immuneUntil.remove(entity.getUniqueId());
            return false;
        }
        return true;
    }

    /** Roots the entity for {@code ticks}. Returns false if it was gone or immune. */
    public boolean root(LivingEntity victim, int ticks) {
        if (Targets.isGone(victim) || isImmune(victim)) return false;

        int tick = Bukkit.getCurrentTick();
        immuneUntil.values().removeIf(until -> until <= tick); // entities never asked about again
        immuneUntil.put(victim.getUniqueId(), tick + ticks + IMMUNITY_TICKS);

        victim.addPotionEffect(new PotionEffect(
                PotionEffectType.SLOWNESS, ticks, SLOW_AMPLIFIER, false, false, true));
        addModifier(victim, Attribute.JUMP_STRENGTH, jumpLockKey, -1.0, AttributeModifier.Operation.ADD_SCALAR);
        addModifier(victim, Attribute.KNOCKBACK_RESISTANCE, knockbackKey, 1.0, AttributeModifier.Operation.ADD_NUMBER);

        World world = victim.getWorld();
        Location feet = victim.getLocation();
        world.playSound(feet, Sound.BLOCK_ROOTS_BREAK, 1f, 0.6f);
        world.playSound(feet, Sound.BLOCK_SWEET_BERRY_BUSH_BREAK, 1f, 0.8f);
        world.spawnParticle(Particle.BLOCK, feet.clone().add(0, 0.2, 0), 30, 0.4, 0.2, 0.4, 0.0, THORN_BLOCK);

        BukkitTask task = new BukkitRunnable() {
            private int elapsed = 0;

            @Override
            public void run() {
                if (Targets.isGone(victim) || elapsed >= ticks) {
                    release(victim);
                    return;
                }
                if (elapsed % 2 == 0) thorns(victim, elapsed);
                elapsed++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
        rooted.put(victim.getUniqueId(), task);
        return true;
    }

    /** A ring of thorns around the feet that creeps up the legs. */
    private void thorns(LivingEntity victim, int elapsed) {
        Location feet = victim.getLocation();
        World world = victim.getWorld();
        double rise = Math.min(1.2, 0.2 + elapsed * 0.04);
        double radius = Math.max(0.5, victim.getWidth() * 0.75);
        int points = 8;
        double twist = elapsed * 0.35;
        for (int i = 0; i < points; i++) {
            double angle = twist + Math.PI * 2 * i / points;
            Location at = feet.clone().add(Math.cos(angle) * radius, rise * (i % 2 == 0 ? 1.0 : 0.5), Math.sin(angle) * radius);
            world.spawnParticle(Particle.DUST, at, 1, 0.02, 0.02, 0.02, 0.0, THORN_RED);
        }
        world.spawnParticle(Particle.BLOCK, feet.clone().add(0, 0.1, 0), 2, radius * 0.6, 0.05, radius * 0.6, 0.0, THORN_BLOCK);
    }

    private void release(LivingEntity victim) {
        BukkitTask task = rooted.remove(victim.getUniqueId());
        if (task == null) return;
        task.cancel();

        removeModifier(victim, Attribute.JUMP_STRENGTH, jumpLockKey);
        removeModifier(victim, Attribute.KNOCKBACK_RESISTANCE, knockbackKey);
        PotionEffect slowness = victim.getPotionEffect(PotionEffectType.SLOWNESS);
        if (slowness != null && slowness.getAmplifier() == SLOW_AMPLIFIER) victim.removePotionEffect(PotionEffectType.SLOWNESS);

        if (victim.isValid()) {
            victim.getWorld().playSound(victim.getLocation(), Sound.BLOCK_ROOTS_BREAK, 0.8f, 1.2f);
            victim.getWorld().spawnParticle(Particle.BLOCK, victim.getLocation().add(0, 0.3, 0),
                    20, 0.4, 0.3, 0.4, 0.0, THORN_BLOCK);
        }
    }

    private static void addModifier(LivingEntity entity, Attribute attribute, NamespacedKey key, double amount,
                                    AttributeModifier.Operation operation) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null || instance.getModifier(key) != null) return;
        instance.addTransientModifier(new AttributeModifier(key, amount, operation, EquipmentSlotGroup.ANY));
    }

    private static void removeModifier(LivingEntity entity, Attribute attribute, NamespacedKey key) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null) instance.removeModifier(key);
    }

    /** Frees the entity and forgets its immunity (it died, or the player quit). */
    public void clear(LivingEntity entity) {
        release(entity);
        immuneUntil.remove(entity.getUniqueId());
    }

    /** Frees everyone; call from onDisable. */
    public void shutdown() {
        for (UUID id : new ArrayList<>(rooted.keySet())) {
            if (Bukkit.getEntity(id) instanceof LivingEntity living) {
                release(living);
            } else {
                BukkitTask task = rooted.remove(id);
                if (task != null) task.cancel();
            }
        }
        rooted.clear();
        immuneUntil.clear();
    }
}
