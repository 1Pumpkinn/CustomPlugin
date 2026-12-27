package net.rose.customplugin.feature.spawn;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import org.bukkit.World;

/** The only class that touches the WorldGuard API, so {@link SpawnZone} still loads when WorldGuard is missing. */
final class WorldGuardRegion {

    private WorldGuardRegion() {
    }

    static ProtectedRegion find(String name, World world) {
        RegionManager manager = WorldGuard.getInstance().getPlatform().getRegionContainer()
                .get(BukkitAdapter.adapt(world));
        return manager == null ? null : manager.getRegion(name);
    }

    static boolean contains(ProtectedRegion region, int x, int y, int z) {
        return region.contains(x, y, z);
    }

    /** True if the location is within the region's bounding box grown by the given distance. */
    static boolean isNear(ProtectedRegion region, double x, double y, double z, double distance) {
        return x >= region.getMinimumPoint().x() - distance && x < region.getMaximumPoint().x() + 1 + distance
                && y >= region.getMinimumPoint().y() - distance && y < region.getMaximumPoint().y() + 1 + distance
                && z >= region.getMinimumPoint().z() - distance && z < region.getMaximumPoint().z() + 1 + distance;
    }

    /** The middle of the region's bounding box as {x, z}. */
    static double[] center(ProtectedRegion region) {
        return new double[]{
                (region.getMinimumPoint().x() + region.getMaximumPoint().x() + 1) / 2.0,
                (region.getMinimumPoint().z() + region.getMaximumPoint().z() + 1) / 2.0};
    }
}
