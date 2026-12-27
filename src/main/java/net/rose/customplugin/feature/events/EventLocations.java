package net.rose.customplugin.feature.events;

import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * Finds where events happen: a random dry spot on the surface inside a circle (centered on the world spawn, or on
 * events.center-x / center-z when events.use-world-spawn is false; events.radius), inside the world border, outside
 * the spawn zone and at least events.min-spawn-distance from the world spawn. An event can ask for its own distance
 * range from the world spawn (the capture point stays fairly close to it).
 * Chunks are loaded without freezing the server, so every answer comes through a callback on the main thread.
 */
public final class EventLocations {

    private static final int ATTEMPTS = 25;

    private final JavaPlugin plugin;

    public EventLocations(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** The world events happen in ({@code events.world}), or the first overworld. */
    public World world() {
        World named = Bukkit.getWorld(plugin.getConfig().getString("events.world", "world"));
        if (named != null) return named;
        for (World world : Bukkit.getWorlds()) {
            if (world.getEnvironment() == World.Environment.NORMAL) return world;
        }
        return Bukkit.getWorlds().get(0);
    }

    /** The center of the events circle: the world spawn, unless {@code events.use-world-spawn} is false. */
    public Location center() {
        World world = world();
        if (plugin.getConfig().getBoolean("events.use-world-spawn", true)) return world.getSpawnLocation();
        return new Location(world, plugin.getConfig().getDouble("events.center-x", 0),
                world.getSpawnLocation().getY(), plugin.getConfig().getDouble("events.center-z", 0));
    }

    /** A random good spot (the block above the surface), or null to the callback if none was found. */
    public void pick(Consumer<Location> done) {
        double radius = Math.max(10, plugin.getConfig().getDouble("events.radius", 500));
        pick(plugin.getConfig().getDouble("events.min-spawn-distance", 100), radius, done);
    }

    /**
     * Like {@link #pick(Consumer)} but between {@code minDistance} and {@code maxDistance} blocks from the world
     * spawn (the spawn zone is still left out).
     */
    public void pick(double minDistance, double maxDistance, Consumer<Location> done) {
        double min = Math.max(0, minDistance);
        double max = Math.max(min + 10, maxDistance);
        attempt(0, min, max, done);
    }

    private void attempt(int number, double min, double max, Consumer<Location> done) {
        if (number >= ATTEMPTS) {
            done.accept(null);
            return;
        }
        World world = world();
        Location spawn = world.getSpawnLocation();
        Location center = center();

        // A spot between min and max blocks from the world spawn, spread evenly over that ring. The events circle is
        // centered on the spawn unless a center was set, so the ring is around the spawn and the circle only
        // matters when it is moved elsewhere.
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double angle = random.nextDouble(0, Math.PI * 2);
        double distance = Math.sqrt(random.nextDouble(min * min, max * max));
        int x = (int) Math.floor(spawn.getX() + Math.cos(angle) * distance);
        int z = (int) Math.floor(spawn.getZ() + Math.sin(angle) * distance);

        double circle = Math.max(10, plugin.getConfig().getDouble("events.radius", 500));
        double cx = x + 0.5 - center.getX();
        double cz = z + 0.5 - center.getZ();
        if (cx * cx + cz * cz > circle * circle) {
            attempt(number + 1, min, max, done);
            return;
        }

        resolve(world, x, z, location -> {
            if (location != null && allowed(location, min)) done.accept(location);
            else attempt(number + 1, min, max, done);
        });
    }

    /** The spot on the surface of the column x, z (null if it is water, lava or empty). */
    public void resolve(World world, int x, int z, Consumer<Location> done) {
        world.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk -> Bukkit.getScheduler().runTask(plugin, () -> {
            Block top = world.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
            if (top.isLiquid() || top.getType().isAir()) {
                done.accept(null);
                return;
            }
            done.accept(new Location(world, x + 0.5, top.getY() + 1, z + 0.5));
        }));
    }

    private boolean allowed(Location location, double minimum) {
        World world = location.getWorld();
        if (!world.getWorldBorder().isInside(location)) return false;
        if (AbilityZone.contains(location)) return false;
        Location spawn = world.getSpawnLocation();
        double dx = location.getX() - spawn.getX();
        double dz = location.getZ() - spawn.getZ();
        return dx * dx + dz * dz >= minimum * minimum;
    }
}
