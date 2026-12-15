package net.rose.customPlugin.weapon.snowbow;

import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Traps players, mobs and mannequins in an ice block: they can't walk or jump, but they can still look around (and
 * fall, and fight back). The block is a {@link BlockDisplay} around their feet that follows their position (never their rotation, so it stays
 * fixed while they look around) until it thaws.
 *
 * <p>The hold is the same for everything trapped and never touches the camera: movement speed and jump strength are
 * multiplied by 0 (attribute modifiers, so milk can't clear them and a restart can't keep them) and knockback resistance
 * is full. {@link SnowBowListener} cancels knockback and pushes ({@link #isEncased}) and snaps a player back if
 * something still moves them. A mob also has its AI switched off; an entity with no movement speed attribute is held by
 * Slowness VII instead.
 *
 * <p>One timer runs while anything is trapped and stops itself when nothing is, so an idle server pays nothing. Every
 * block is non-persistent and removed on thaw, on death, on quit and in {@link #shutdown()}, so none is ever left
 * behind by a restart or reload.
 */
final class IceBlockEffect {

    private static final int SLOW_AMPLIFIER = 6; // Slowness VII: movement speed multiplied by 0 (fallback only)
    private static final int PARTICLE_EVERY_TICKS = 6;
    private static final BlockData ICE = Material.ICE.createBlockData();

    private static final class Encased {
        private final LivingEntity victim;
        private final BlockDisplay display;
        private int endsAtTick;

        private Encased(LivingEntity victim, BlockDisplay display, int endsAtTick) {
            this.victim = victim;
            this.display = display;
            this.endsAtTick = endsAtTick;
        }
    }

    private final JavaPlugin plugin;
    private final NamespacedKey speedLockKey;
    private final NamespacedKey jumpLockKey;
    private final NamespacedKey knockbackKey;
    private final Map<UUID, Encased> encased = new HashMap<>();
    private BukkitTask task;

    IceBlockEffect(JavaPlugin plugin) {
        this.plugin = plugin;
        this.speedLockKey = new NamespacedKey(plugin, "snow_bow_ice_speed");
        this.jumpLockKey = new NamespacedKey(plugin, "snow_bow_ice_jump");
        this.knockbackKey = new NamespacedKey(plugin, "snow_bow_ice_knockback");
    }

    /** Whether the entity is trapped right now. */
    boolean isEncased(LivingEntity entity) {
        return encased.containsKey(entity.getUniqueId());
    }

    /** Traps the target for {@code ticks}. One that is already trapped keeps its block and gets the full time again. */
    void encase(LivingEntity victim, int ticks) {
        int endsAt = Bukkit.getCurrentTick() + ticks;
        Encased already = encased.get(victim.getUniqueId());
        if (already != null) {
            already.endsAtTick = endsAt;
            hold(victim, ticks);
            return;
        }

        // Stop any momentum (a sprint, a slide) before the hold starts. The entry is not in the map yet, so the
        // velocity event this fires for a player is not cancelled by the listener.
        Vector momentum = victim.getVelocity();
        victim.setVelocity(new Vector(0, Math.min(0, momentum.getY()), 0));

        Transformation hidden = transformation(victim, 0.05f);
        Transformation grown = transformation(victim, 1f);
        BlockDisplay display = victim.getWorld().spawn(anchor(victim.getLocation()), BlockDisplay.class, d -> {
            d.setBlock(ICE);
            d.setBillboard(Display.Billboard.FIXED); // never turns to face anyone
            d.setTransformation(hidden);
            d.setTeleportDuration(1);
            d.setShadowRadius(0f);
            d.setBrightness(new Display.Brightness(10, 12));
            d.setPersistent(false);
            d.setInvulnerable(true);
            d.addScoreboardTag(Targets.HELPER_TAG);
        });
        Encased entry = new Encased(victim, display, endsAt);
        encased.put(victim.getUniqueId(), entry);

        // The block grows out of the ground instead of popping in.
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!display.isValid()) return;
            display.setInterpolationDelay(0);
            display.setInterpolationDuration(3);
            display.setTransformation(grown);
        }, 1L);

        hold(victim, ticks);

        Location at = victim.getLocation();
        victim.getWorld().playSound(at, Sound.ENTITY_PLAYER_HURT_FREEZE, 1f, 1f);
        victim.getWorld().playSound(at, Sound.BLOCK_GLASS_PLACE, 1f, 0.8f);
        ensureTask();
    }

    /** Frees a player who left or died, without the shatter effects. */
    void forget(Player player) {
        Encased entry = encased.remove(player.getUniqueId());
        if (entry != null) thaw(entry, false);
    }

    /** Thaws everything and removes every block; call from {@code onDisable}. */
    void shutdown() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (Encased entry : new ArrayList<>(encased.values())) thaw(entry, false);
        encased.clear();
    }

    // ---------------------------------------------------------------- Internals

    private void ensureTask() {
        if (task != null) return;
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    private void tick() {
        int now = Bukkit.getCurrentTick();
        Iterator<Encased> it = encased.values().iterator();
        while (it.hasNext()) {
            Encased entry = it.next();
            LivingEntity victim = entry.victim;
            boolean over = Targets.isGone(victim) || !entry.display.isValid() || now >= entry.endsAtTick;
            if (over) {
                it.remove();
                thaw(entry, !Targets.isGone(victim));
                continue;
            }

            // Players are kept still by the listener (it cancels their velocity events); anything else that gets
            // shoved sideways by a plain setVelocity has the sideways part removed here. Falling is left alone.
            if (!(victim instanceof Player)) {
                Vector velocity = victim.getVelocity();
                if (velocity.getX() != 0 || velocity.getZ() != 0) {
                    victim.setVelocity(new Vector(0, velocity.getY(), 0));
                }
            }

            // The block follows its victim's position (they can still fall) but never their rotation: looking around
            // must not turn or shift the block, so it is only moved when the victim's feet actually moved.
            Location feet = victim.getLocation();
            Location shown = entry.display.getLocation();
            if (shown.getX() != feet.getX() || shown.getY() != feet.getY() || shown.getZ() != feet.getZ()
                    || shown.getYaw() != 0f || shown.getPitch() != 0f) {
                entry.display.teleport(anchor(feet));
            }
            if (now % PARTICLE_EVERY_TICKS == 0) {
                victim.getWorld().spawnParticle(Particle.SNOWFLAKE, victim.getLocation().add(0, 1.0, 0),
                        3, 0.4, 0.6, 0.4, 0.01);
            }
        }
        if (encased.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    /** The same spot with a fixed rotation, so the block's orientation never depends on where its victim looks. */
    private static Location anchor(Location at) {
        Location fixed = at.clone();
        fixed.setYaw(0f);
        fixed.setPitch(0f);
        return fixed;
    }

    /** Removes the block and gives the target their AI back. {@code shatter} adds the breaking sound and ice shards. */
    private void thaw(Encased entry, boolean shatter) {
        LivingEntity victim = entry.victim;
        if (entry.display.isValid()) entry.display.remove();
        unlock(victim);
        if (victim instanceof Mob mob && mob.isValid()) mob.setAware(true);
        if (shatter && victim.isValid()) {
            Location at = victim.getLocation().add(0, 0.8, 0);
            victim.getWorld().spawnParticle(Particle.BLOCK, at, 30, 0.4, 0.5, 0.4, 0.1, ICE);
            victim.getWorld().playSound(at, Sound.BLOCK_GLASS_BREAK, 1f, 1f);
        }
    }

    /**
     * Holds the target in place: no walking (movement speed x0), no jumping (jump strength x0), no knockback (full
     * resistance). The camera is untouched, so a player can still look around. Safe to call again on a target that is
     * already held; {@code ticks} only matters for the Slowness fallback.
     */
    private void hold(LivingEntity victim, int ticks) {
        boolean slowable = addModifier(victim, Attribute.MOVEMENT_SPEED, speedLockKey, -1.0,
                AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        addModifier(victim, Attribute.JUMP_STRENGTH, jumpLockKey, -1.0, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        addModifier(victim, Attribute.KNOCKBACK_RESISTANCE, knockbackKey, 1.0, AttributeModifier.Operation.ADD_NUMBER);

        if (victim instanceof Mob mob) mob.setAware(false); // can't target or attack; gravity still works
        if (!slowable && !(victim instanceof Player)) {
            victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, SLOW_AMPLIFIER, false, false, true));
        }
    }

    /** Takes the hold off again (and the Slowness fallback, if it was used). */
    private void unlock(LivingEntity victim) {
        removeModifier(victim, Attribute.MOVEMENT_SPEED, speedLockKey);
        removeModifier(victim, Attribute.JUMP_STRENGTH, jumpLockKey);
        removeModifier(victim, Attribute.KNOCKBACK_RESISTANCE, knockbackKey);
        PotionEffect slowness = victim.getPotionEffect(PotionEffectType.SLOWNESS);
        if (slowness != null && slowness.getAmplifier() == SLOW_AMPLIFIER) victim.removePotionEffect(PotionEffectType.SLOWNESS);
    }

    /** Adds a transient (never saved) modifier. Returns whether the entity has that attribute at all. */
    private static boolean addModifier(LivingEntity entity, Attribute attribute, NamespacedKey key, double amount,
                                       AttributeModifier.Operation operation) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) return false;
        if (instance.getModifier(key) == null) {
            instance.addTransientModifier(new AttributeModifier(key, amount, operation, EquipmentSlotGroup.ANY));
        }
        return true;
    }

    private static void removeModifier(LivingEntity entity, Attribute attribute, NamespacedKey key) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null) instance.removeModifier(key);
    }

    /**
     * The block's size from its victim's hitbox: a little wider than they are, and about two thirds of their height,
     * so it holds the feet and legs and a player's head and eyes stay clear of it.
     */
    private static Transformation transformation(LivingEntity victim, float growth) {
        BoundingBox box = victim.getBoundingBox();
        float width = (float) Math.max(0.9, Math.max(box.getWidthX(), box.getWidthZ()) + 0.4) * growth;
        float height = (float) Math.max(0.8, box.getHeight() * 0.7) * growth;
        return new Transformation(new Vector3f(-width / 2f, 0f, -width / 2f), new AxisAngle4f(),
                new Vector3f(width, height, width), new AxisAngle4f());
    }
}