package net.rose.customPlugin.events;

import net.rose.customPlugin.spawn.AbilityZone;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * Finds where events happen: a random dry spot on the surface inside a circle (events.center-x, center-z, radius),
 * inside the world border, outside the spawn zone and at least events.min-spawn-distance from the world spawn.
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

    /** A random good spot (the block above the surface), or null to the callback if none was found. */
    public void pick(Consumer<Location> done) {
        attempt(0, done);
    }

    private void attempt(int number, Consumer<Location> done) {
        if (number >= ATTEMPTS) {
            done.accept(null);
            return;
        }
        World world = world();
        double radius = Math.max(10, plugin.getConfig().getDouble("events.radius", 1000));
        double centerX = plugin.getConfig().getDouble("events.center-x", 0);
        double centerZ = plugin.getConfig().getDouble("events.center-z", 0);

        ThreadLocalRandom random = ThreadLocalRandom.current();
        double angle = random.nextDouble(0, Math.PI * 2);
        double distance = radius * Math.sqrt(random.nextDouble()); // even spread over the circle
        int x = (int) Math.floor(centerX + Math.cos(angle) * distance);
        int z = (int) Math.floor(centerZ + Math.sin(angle) * distance);

        resolve(world, x, z, location -> {
            if (location != null && allowed(location)) done.accept(location);
            else attempt(number + 1, done);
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

    private boolean allowed(Location location) {
        World world = location.getWorld();
        if (!world.getWorldBorder().isInside(location)) return false;
        if (AbilityZone.contains(location)) return false;
        double minimum = plugin.getConfig().getDouble("events.min-spawn-distance", 200);
        Location spawn = world.getSpawnLocation();
        double dx = location.getX() - spawn.getX();
        double dz = location.getZ() - spawn.getZ();
        return dx * dx + dz * dz >= minimum * minimum;
    }
}
