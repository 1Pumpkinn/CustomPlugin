package net.rose.customplugin.feature.crate;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.Arrays;

/** A block in a world, by world name, so it can be saved and compared. */
public record BlockPos(String world, int x, int y, int z) {

    public static BlockPos of(Block block) {
        return new BlockPos(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
    }

    /** Reads {@code world;x;y;z}, or null if the text is not that. */
    public static BlockPos parse(String text) {
        if (text == null) return null;
        String[] parts = text.split(";");
        if (parts.length < 4) return null;
        try {
            int n = parts.length;
            return new BlockPos(String.join(";", Arrays.copyOfRange(parts, 0, n - 3)),
                    Integer.parseInt(parts[n - 3]), Integer.parseInt(parts[n - 2]), Integer.parseInt(parts[n - 1]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public String serialize() {
        return world + ";" + x + ";" + y + ";" + z;
    }

    /** The middle of the block, or null if its world is not loaded. */
    public Location center() {
        World found = org.bukkit.Bukkit.getWorld(world);
        return found == null ? null : new Location(found, x + 0.5, y + 0.5, z + 0.5);
    }
}
