package net.rose.customPlugin.fishing;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * The one area where fishing works (saved in fishing-area.yml, set with /fishingarea). It is a cuboid made of two
 * corners or a square around a player. While no area is set, fishing is not restricted.
 */
public final class FishingArea {

    private final JavaPlugin plugin;
    private final File file;

    private String world;
    private int[] pos1; // x, y, z of the first corner block
    private int[] pos2;

    public FishingArea(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "fishing-area.yml");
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
        if (pos1 != null) yaml.set("pos1", List.of(pos1[0], pos1[1], pos1[2]));
        if (pos2 != null) yaml.set("pos2", List.of(pos2[0], pos2[1], pos2[2]));
        try {
            plugin.getDataFolder().mkdirs();
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save fishing-area.yml: " + e.getMessage());
        }
    }

    private static int[] toArray(List<Integer> list) {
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

    /** A square area of the given radius around the location, from the bottom to the top of the world. */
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

    /** Whether an area is set. If not, fishing works everywhere. */
    public boolean isDefined() {
        return world != null && pos1 != null && pos2 != null;
    }

    public boolean contains(Location location) {
        if (!isDefined() || location == null || location.getWorld() == null) return false;
        if (!location.getWorld().getName().equals(world)) return false;

        double x = location.getX();
        double y = location.getY();
        double z = location.getZ();
        return x >= Math.min(pos1[0], pos2[0]) && x < Math.max(pos1[0], pos2[0]) + 1
                && y >= Math.min(pos1[1], pos2[1]) && y < Math.max(pos1[1], pos2[1]) + 1
                && z >= Math.min(pos1[2], pos2[2]) && z < Math.max(pos1[2], pos2[2]) + 1;
    }

    /** The name of the world the area is in, or null if no area is set. */
    public String worldName() {
        return isDefined() ? world : null;
    }

    /** The area's box as {minX, minY, minZ, maxX, maxY, maxZ}, where max is the far edge of the last block. Null if no area is set. */
    public double[] bounds() {
        if (!isDefined()) return null;
        return new double[]{
                Math.min(pos1[0], pos2[0]), Math.min(pos1[1], pos2[1]), Math.min(pos1[2], pos2[2]),
                Math.max(pos1[0], pos2[0]) + 1, Math.max(pos1[1], pos2[1]) + 1, Math.max(pos1[2], pos2[2]) + 1};
    }

    public String describe() {
        if (world == null || (pos1 == null && pos2 == null)) return "No fishing area is set, so fishing works everywhere.";
        String a = pos1 == null ? "not set" : pos1[0] + ", " + pos1[1] + ", " + pos1[2];
        String b = pos2 == null ? "not set" : pos2[0] + ", " + pos2[1] + ", " + pos2[2];
        return "Fishing area in " + world + ": pos1 " + a + " | pos2 " + b
                + (isDefined() ? "" : " (set both corners to turn it on; fishing is not restricted until then)");
    }
}
