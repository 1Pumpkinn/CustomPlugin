package net.rose.customPlugin.weapon.gingerbreadshield;

import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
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

    /** Crumbs fall around {@code owner}. Their earlier patch, if any, is replaced. */
    void spill(Player owner) {
        removeOwned(owner);
        Location spot = owner.getLocation();
        spot.setY(Ground.y(spot, spot.getY()));
        World world = spot.getWorld();
        world.spawnParticle(Particle.BLOCK, spot.clone().add(0, 1.6, 0), 40, 1.0, 0.3, 1.0, 0.0, CRUMB);
        patches.add(new Patch(owner, spot));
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

    private boolean covers(Patch patch, Player player) {
        Location at = player.getLocation();
        if (!at.getWorld().equals(patch.center.getWorld())) return false;
        double dx = at.getX() - patch.center.getX();
        double dz = at.getZ() - patch.center.getZ();
        if (dx * dx + dz * dz > RADIUS * RADIUS) return false;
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
            if (patch.age % PARTICLE_EVERY == 0) {
                world.spawnParticle(Particle.DUST, patch.center.clone().add(0, 0.1, 0), 10,
                        RADIUS * 0.5, 0.02, RADIUS * 0.5, 0.0, DUST);
            }
            for (Entity entity : world.getNearbyEntities(patch.center, RADIUS, ABOVE + 1, RADIUS)) {
                if (!(entity instanceof Player player) || !covers(patch, player)) continue;
                if (!Targets.isValidPlayer(patch.owner, player)) continue;
                slow(player);
                if (player.isSprinting()) player.setSprinting(false);
            }
        }
        stopIfIdle();
    }

    private void slow(Player player) {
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
        private int age;

        private Patch(Player owner, Location center) {
            this.owner = owner;
            this.center = center;
        }
    }
}
