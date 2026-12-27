package net.rose.customplugin.feature.fishing;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * /fishingarea show: draws the walls of the fishing area with particles, only for the player who asked, and only
 * the part near them (so a huge area stays cheap). It turns off by itself after a minute, or when asked again.
 */
public final class FishingAreaVisualizer {

    private static final int RANGE = 24;          // how far from the player walls are drawn, in blocks
    private static final int HEIGHT = 8;          // how far above and below the player walls are drawn
    private static final int STEP_Y = 2;          // gap between particles going up a wall
    private static final long PERIOD_TICKS = 10L; // redraw twice a second
    private static final int MAX_TICKS = 20 * 60;

    private final JavaPlugin plugin;
    private final FishingArea area;
    private final Map<UUID, BukkitTask> running = new HashMap<>();

    public FishingAreaVisualizer(JavaPlugin plugin, FishingArea area) {
        this.plugin = plugin;
        this.area = area;
    }

    /** Turns the display on for a player, or off if it was on. Returns true if it is now on. */
    public boolean toggle(Player player) {
        if (stop(player)) return false;

        BukkitTask task = new BukkitRunnable() {
            private int ticks;

            @Override
            public void run() {
                ticks += (int) PERIOD_TICKS;
                if (!player.isOnline() || ticks > MAX_TICKS || !area.isDefined()) {
                    running.remove(player.getUniqueId());
                    cancel();
                    return;
                }
                draw(player);
            }
        }.runTaskTimer(plugin, 0L, PERIOD_TICKS);
        running.put(player.getUniqueId(), task);
        return true;
    }

    public boolean stop(Player player) {
        BukkitTask task = running.remove(player.getUniqueId());
        if (task == null) return false;
        task.cancel();
        return true;
    }

    private void draw(Player player) {
        double[] b = area.bounds();
        Location at = player.getLocation();
        if (b == null || !at.getWorld().getName().equals(area.worldName())) return;

        double yFrom = Math.max(b[1], Math.floor(at.getY()) - HEIGHT);
        double yTo = Math.min(b[4], Math.floor(at.getY()) + HEIGHT);

        // The two walls at the west and east edge (x = minX / maxX), running along z.
        for (double x : new double[]{b[0], b[3]}) {
            if (Math.abs(at.getX() - x) > RANGE) continue;
            wall(player, x, true, Math.max(b[2], at.getZ() - RANGE), Math.min(b[5], at.getZ() + RANGE), yFrom, yTo);
        }
        // The two walls at the north and south edge (z = minZ / maxZ), running along x.
        for (double z : new double[]{b[2], b[5]}) {
            if (Math.abs(at.getZ() - z) > RANGE) continue;
            wall(player, z, false, Math.max(b[0], at.getX() - RANGE), Math.min(b[3], at.getX() + RANGE), yFrom, yTo);
        }
    }

    /** One wall piece: a fixed coordinate on one axis, spread along the other, from yFrom to yTo. */
    private void wall(Player player, double fixed, boolean fixedIsX, double from, double to, double yFrom, double yTo) {
        double startY = Math.floor(yFrom / STEP_Y) * STEP_Y;
        for (double along = Math.floor(from); along <= to; along += 1.0) {
            for (double y = startY; y <= yTo; y += STEP_Y) {
                if (y < yFrom - STEP_Y) continue;
                double x = fixedIsX ? fixed : along;
                double z = fixedIsX ? along : fixed;
                player.spawnParticle(Particle.END_ROD, x, y + 0.5, z, 1, 0, 0, 0, 0);
            }
        }
    }
}
