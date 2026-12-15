package net.rose.customPlugin.weapon.snowbow;

import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Traps players, mobs and mannequins in an ice block: they can't walk or jump, but they can still look around (and
 * fall, and fight back). The block is a {@link BlockDisplay} around their feet that follows them until it thaws.
 *
 * <p>How the hold works depends on what is trapped. A player's steps and jumps are cancelled by
 * {@link SnowBowListener} (it asks {@link #isEncased}); a mob has its AI switched off; anything else (a mannequin) is held
 * by Slowness VII, which multiplies its movement speed by 0.
 *
 * <p>One timer runs while anything is trapped and stops itself when nothing is, so an idle server pays nothing. Every
 * block is non-persistent and removed on thaw, on death, on quit and in {@link #shutdown()}, so none is ever left
 * behind by a restart or reload.
 */
final class IceBlockEffect {

    private static final int SLOW_AMPLIFIER = 6; // Slowness VII: movement speed multiplied by 0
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
    private final Map<UUID, Encased> encased = new HashMap<>();
    private BukkitTask task;

    IceBlockEffect(JavaPlugin plugin) {
        this.plugin = plugin;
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
            holdNonPlayer(victim, ticks);
            return;
        }

        Transformation hidden = transformation(victim, 0.05f);
        Transformation grown = transformation(victim, 1f);
        BlockDisplay display = victim.getWorld().spawn(victim.getLocation(), BlockDisplay.class, d -> {
            d.setBlock(ICE);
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

        holdNonPlayer(victim, ticks);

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

            // The block follows its victim (they can still fall, or be pushed by something that is not a step).
            entry.display.teleport(victim.getLocation());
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

    /** Removes the block and gives the target their AI back. {@code shatter} adds the breaking sound and ice shards. */
    private void thaw(Encased entry, boolean shatter) {
        LivingEntity victim = entry.victim;
        if (entry.display.isValid()) entry.display.remove();
        if (victim instanceof Mob mob && mob.isValid()) mob.setAware(true);
        if (shatter && victim.isValid()) {
            Location at = victim.getLocation().add(0, 0.8, 0);
            victim.getWorld().spawnParticle(Particle.BLOCK, at, 30, 0.4, 0.5, 0.4, 0.1, ICE);
            victim.getWorld().playSound(at, Sound.BLOCK_GLASS_BREAK, 1f, 1f);
        }
    }

    /** Mobs lose their AI, anything else that is not a player is slowed to a stop; players are held by the listener. */
    private void holdNonPlayer(LivingEntity victim, int ticks) {
        if (victim instanceof Player) return;
        if (victim instanceof Mob mob) {
            mob.setAware(false); // can't walk, target or attack; gravity and knockback still work
            return;
        }
        victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, SLOW_AMPLIFIER, false, false, true));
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
