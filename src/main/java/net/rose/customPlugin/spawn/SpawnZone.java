package net.rose.customPlugin.spawn;

import org.bukkit.Location;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;

/**
 * The spawn region. It is the WorldGuard region named by combat.spawn-zone.region in config.yml (spawnarea). When
 * WorldGuard or that region is missing in a world, it falls back to a cuboid saved in spawn-zone.yml (see
 * /spawnzone). Players in combat can't enter it (the "no combat entry" flag, see
 * {@link net.rose.customPlugin.spawn.SpawnZoneListener}).
 */
public final class SpawnZone {

    private final JavaPlugin plugin;
    private final File file;

    private String world;
    private int[] pos1; // x, y, z of the first corner block
    private int[] pos2;

    public SpawnZone(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "spawn-zone.yml");
        load();
    }

    public void load() {
        world = null;
        pos1 = null;
        pos2 = null;
        if (!file.exists()) return;

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        world = yaml.getString("world");
        if (yaml.isList("pos1") && yaml.isList("pos2")) {
            pos1 = toArray(yaml.getIntegerList("pos1"));
            pos2 = toArray(yaml.getIntegerList("pos2"));
        }
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("world", world);
        if (pos1 != null) yaml.set("pos1", java.util.List.of(pos1[0], pos1[1], pos1[2]));
        if (pos2 != null) yaml.set("pos2", java.util.List.of(pos2[0], pos2[1], pos2[2]));
        try {
            plugin.getDataFolder().mkdirs();
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save spawn-zone.yml: " + e.getMessage());
        }
    }

    private static int[] toArray(java.util.List<Integer> list) {
        return list.size() == 3 ? new int[]{list.get(0), list.get(1), list.get(2)} : null;
    }

    /** Sets corner 1 (index 0) or corner 2 (index 1). Changing the world drops the other corner. */
    public void setCorner(int index, Location location) {
        String newWorld = location.getWorld().getName();
        if (world != null && !world.equals(newWorld)) {
            pos1 = null;
            pos2 = null;
        }
        world = newWorld;
        int[] corner = {location.getBlockX(), location.getBlockY(), location.getBlockZ()};
        if (index == 0) pos1 = corner;
        else pos2 = corner;
        save();
    }

    /** A square zone of the given radius around the location, from the bottom to the top of the world. */
    public void setRadius(Location center, int radius) {
        World w = center.getWorld();
        world = w.getName();
        pos1 = new int[]{center.getBlockX() - radius, w.getMinHeight(), center.getBlockZ() - radius};
        pos2 = new int[]{center.getBlockX() + radius, w.getMaxHeight() - 1, center.getBlockZ() + radius};
        save();
    }

    public void clear() {
        world = null;
        pos1 = null;
        pos2 = null;
        if (file.exists()) file.delete();
    }

    public boolean isDefined() {
        return worldGuardEnabled() || cuboidDefined();
    }

    private boolean cuboidDefined() {
        return world != null && pos1 != null && pos2 != null;
    }

    private boolean worldGuardEnabled() {
        return plugin.getServer().getPluginManager().isPluginEnabled("WorldGuard");
    }

    public String regionName() {
        return plugin.getConfig().getString("combat.spawn-zone.region", "spawnarea");
    }

    /** The WorldGuard region in the location's world, or null if WorldGuard or the region is missing. */
    private ProtectedRegion region(World w) {
        if (w == null || !worldGuardEnabled()) return null;
        try {
            return WorldGuardRegion.find(regionName(), w);
        } catch (Throwable t) {
            return null;
        }
    }

    public boolean contains(Location location) {
        if (location == null || location.getWorld() == null) return false;

        ProtectedRegion region = region(location.getWorld());
        if (region != null) {
            return WorldGuardRegion.contains(region, location.getBlockX(), location.getBlockY(), location.getBlockZ());
        }
        return cuboidContains(location);
    }

    /** True if the location is within the given distance of the zone (its bounding box), or inside it. */
    public boolean isNear(Location location, double distance) {
        if (location == null || location.getWorld() == null) return false;

        ProtectedRegion region = region(location.getWorld());
        if (region != null) {
            return WorldGuardRegion.isNear(region, location.getX(), location.getY(), location.getZ(), distance);
        }
        if (!cuboidDefined() || !location.getWorld().getName().equals(world)) return false;
        return location.getX() >= Math.min(pos1[0], pos2[0]) - distance && location.getX() < Math.max(pos1[0], pos2[0]) + 1 + distance
                && location.getY() >= Math.min(pos1[1], pos2[1]) - distance && location.getY() < Math.max(pos1[1], pos2[1]) + 1 + distance
                && location.getZ() >= Math.min(pos1[2], pos2[2]) - distance && location.getZ() < Math.max(pos1[2], pos2[2]) + 1 + distance;
    }

    /**
     * The middle of the zone (the WorldGuard region's bounding box, or the fallback cuboid) in the given world, at the
     * world spawn's height, or null if the zone is not in that world.
     */
    public Location center(World w) {
        if (w == null) return null;
        double y = w.getSpawnLocation().getY();

        ProtectedRegion region = region(w);
        if (region != null) {
            double[] middle = WorldGuardRegion.center(region);
            return new Location(w, middle[0], y, middle[1]);
        }
        if (!cuboidDefined() || !w.getName().equals(world)) return null;
        return new Location(w, (pos1[0] + pos2[0] + 1) / 2.0, y, (pos1[2] + pos2[2] + 1) / 2.0);
    }

    /**
     * True if a move from one place to another gets into the zone from outside it. The path is sampled, so a fast
     * move (wind charge, boat on ice, knockback) can't jump over the border between two ticks.
     */
    public boolean entersBetween(Location from, Location to) {
        if (from == null || to == null || from.getWorld() == null || !from.getWorld().equals(to.getWorld())) return false;
        if (contains(from)) return false;
        if (contains(to)) return true;

        double distance = from.distance(to);
        if (distance <= 1.0) return false;

        int steps = (int) Math.min(40, Math.ceil(distance / 0.5));
        Location point = from.clone();
        for (int i = 1; i < steps; i++) {
            double t = (double) i / steps;
            point.set(from.getX() + (to.getX() - from.getX()) * t,
                    from.getY() + (to.getY() - from.getY()) * t,
                    from.getZ() + (to.getZ() - from.getZ()) * t);
            if (contains(point)) return true;
        }
        return false;
    }

    private boolean cuboidContains(Location location) {
        if (!cuboidDefined()) return false;
        if (!location.getWorld().getName().equals(world)) return false;

        double x = location.getX();
        double y = location.getY();
        double z = location.getZ();
        return x >= Math.min(pos1[0], pos2[0]) && x < Math.max(pos1[0], pos2[0]) + 1
                && y >= Math.min(pos1[1], pos2[1]) && y < Math.max(pos1[1], pos2[1]) + 1
                && z >= Math.min(pos1[2], pos2[2]) && z < Math.max(pos1[2], pos2[2]) + 1;
    }

    public String describe() {
        String guard;
        if (!worldGuardEnabled()) {
            guard = "WorldGuard is not installed.";
        } else {
            int found = 0;
            for (World w : plugin.getServer().getWorlds()) {
                if (region(w) != null) found++;
            }
            guard = found > 0
                    ? "Using the WorldGuard region '" + regionName() + "' (found in " + found + " world(s))."
                    : "WorldGuard has no region named '" + regionName() + "' in any world.";
        }
        if (!cuboidDefined()) return guard + " No fallback cuboid is set.";
        String a = pos1 == null ? "not set" : pos1[0] + ", " + pos1[1] + ", " + pos1[2];
        String b = pos2 == null ? "not set" : pos2[0] + ", " + pos2[1] + ", " + pos2[2];
        return guard + " Fallback cuboid in " + world + ": pos1 " + a + " | pos2 " + b;
    }
}
