package net.rose.customPlugin.weapon.gingerbreadshield;

import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/**
 * Crumbs on the ground left by a disabled Gingerbread Shield. Enemies standing on them get Slowness and can't
 * sprint. One shared task runs while any patch exists. A patch is just particles and a check, no entities.
 */
final class CrumbPatches {

    static final int LAST_TICKS = 8 * 20;

    private static final double RADIUS = 2.2;
    /** For this long after the shield breaks, crumbs keep falling from the owner as they move. */
    private static final int TRAIL_TICKS = 70;
    private static final double TRAIL_RADIUS = 1.5;
    /** A new trail patch is dropped once the owner is this far from the last one. */
    private static final double TRAIL_SPACING = 1.5;
    private static final double BELOW = 0.6;
    private static final double ABOVE = 1.0;
    private static final int SLOW_TICKS = 25;
    private static final int SLOW_AMPLIFIER = 1;
    private static final int REFRESH_BELOW_TICKS = 10;
    private static final int PARTICLE_EVERY = 4;

    private static final BlockData CRUMB = Material.BROWN_TERRACOTTA.createBlockData();
    private static final Particle.DustOptions DUST = new Particle.DustOptions(Color.fromRGB(0xB5763A), 0.9f);

    private final JavaPlugin plugin;
    private final Set<Patch> patches = new HashSet<>();
    private BukkitTask task;

    CrumbPatches(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Crumbs fall around {@code owner} and then keep following them for 3.5s. Their earlier crumbs are replaced. */
    void spill(Player owner) {
        removeOwned(owner);
        Location spot = owner.getLocation();
        spot.setY(Ground.y(spot, spot.getY()));
        World world = spot.getWorld();
        world.spawnParticle(Particle.BLOCK, spot.clone().add(0, 1.6, 0), 40, 1.0, 0.3, 1.0, 0.0, CRUMB);
        Patch origin = new Patch(owner, spot, RADIUS);
        origin.trailLeft = TRAIL_TICKS;
        origin.lastDrop = spot;
        patches.add(origin);
        if (task == null) task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    boolean isCrumbed(Player player) {
        for (Patch patch : patches) {
            if (covers(patch, player) && Targets.isValidPlayer(patch.owner, player)) return true;
        }
        return false;
    }

    void removeOwned(Player owner) {
        patches.removeIf(patch -> patch.owner.equals(owner));
        stopIfIdle();
    }

    void removeAll() {
        patches.clear();
        stopIfIdle();
    }

    private void stopIfIdle() {
        if (patches.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    private boolean covers(Patch patch, LivingEntity entity) {
        Location at = entity.getLocation();
        if (!at.getWorld().equals(patch.center.getWorld())) return false;
        double dx = at.getX() - patch.center.getX();
        double dz = at.getZ() - patch.center.getZ();
        if (dx * dx + dz * dz > patch.radius * patch.radius) return false;
        double dy = at.getY() - patch.center.getY();
        return dy >= -BELOW && dy <= ABOVE;
    }

    private void tick() {
        for (Patch patch : new ArrayList<>(patches)) {
            if (!patch.owner.isOnline() || ++patch.age > LAST_TICKS) {
                patches.remove(patch);
                continue;
            }
            World world = patch.center.getWorld();
            if (patch.trailLeft > 0) dropTrail(patch);
            if (patch.age % PARTICLE_EVERY == 0) {
                int count = Math.max(4, (int) Math.round(10 * patch.radius * patch.radius / (RADIUS * RADIUS)));
                world.spawnParticle(Particle.DUST, patch.center.clone().add(0, 0.1, 0), count,
                        patch.radius * 0.5, 0.02, patch.radius * 0.5, 0.0, DUST);
            }
            for (Entity entity : world.getNearbyEntities(patch.center, patch.radius, ABOVE + 1, patch.radius)) {
                if (!(entity instanceof LivingEntity living) || !covers(patch, living)) continue;
                if (!Targets.isValidTarget(patch.owner, living)) continue; // players, mobs and mannequins
                slow(living);
                if (living instanceof Player player && player.isSprinting()) player.setSprinting(false);
            }
        }
        stopIfIdle();
    }

    /** While the trail lasts, a new small patch is left wherever the owner has walked far enough from the last one. */
    private void dropTrail(Patch origin) {
        origin.trailLeft--;
        Player owner = origin.owner;
        if (owner.isDead() || !owner.getWorld().equals(origin.lastDrop.getWorld())) return;
        Location at = owner.getLocation();
        double dx = at.getX() - origin.lastDrop.getX();
        double dz = at.getZ() - origin.lastDrop.getZ();
        if (dx * dx + dz * dz < TRAIL_SPACING * TRAIL_SPACING) return;

        Location spot = at.clone();
        spot.setY(Ground.y(spot, spot.getY()));
        origin.lastDrop = spot;
        patches.add(new Patch(owner, spot, TRAIL_RADIUS));
        spot.getWorld().spawnParticle(Particle.BLOCK, spot.clone().add(0, 1.2, 0), 10, 0.5, 0.2, 0.5, 0.0, CRUMB);
    }

    private void slow(LivingEntity player) {
        PotionEffect existing = player.getPotionEffect(PotionEffectType.SLOWNESS);
        if (existing != null) {
            if (existing.getAmplifier() > SLOW_AMPLIFIER) return;
            if (existing.getAmplifier() == SLOW_AMPLIFIER && existing.getDuration() > REFRESH_BELOW_TICKS) return;
        }
        player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, SLOW_TICKS, SLOW_AMPLIFIER, false, false, true));
    }

    private static final class Patch {
        private final Player owner;
        private final Location center;
        private final double radius;
        private int age;
        /** Only on the patch left where the shield broke: how long it keeps dropping trail patches. */
        private int trailLeft;
        private Location lastDrop;

        private Patch(Player owner, Location center, double radius) {
            this.owner = owner;
            this.center = center;
            this.radius = radius;
        }
    }
}
