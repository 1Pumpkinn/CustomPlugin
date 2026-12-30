package net.rose.customplugin.weapon.disc;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/** Drops a disc or hat somewhere safe (open, with ground), falling back to the owner then world spawn. */
public final class SafeDrop {

    /** Max blocks to lift out of a block. */
    private static final int MAX_LIFT = 4;

    private SafeDrop() {
    }

    /**
     * Drops an invulnerable, persistent item at {@code at}, the owner or spawn.
     *
     * @param owner may be null or offline
     */
    public static void drop(Location at, ItemStack item, Player owner) {
        Location spot = usable(at);
        if (spot == null && owner != null) spot = usable(owner.getLocation());
        if (spot == null) {
            World world = at.getWorld();
            spot = world.getSpawnLocation().add(0.5, 1.0, 0.5);
        }
        spot.getWorld().dropItem(spot, item, (Item dropped) -> {
            dropped.setVelocity(new Vector());
            dropped.setInvulnerable(true);
            dropped.setUnlimitedLifetime(true);
        });
    }

    /** Usable spot near {@code at}, or null if solid, out of world or over void. */
    private static Location usable(Location at) {
        if (at == null || at.getWorld() == null) return null;
        World world = at.getWorld();
        Location spot = at.clone();
        if (spot.getY() <= world.getMinHeight() || spot.getY() >= world.getMaxHeight()) return null;
        if (!world.isChunkLoaded(spot.getBlockX() >> 4, spot.getBlockZ() >> 4)) return null;

        for (int lift = 0; isSolid(spot); lift++) {
            if (lift >= MAX_LIFT) return null;
            spot.add(0, 1, 0);
            if (spot.getY() >= world.getMaxHeight()) return null;
        }
        return hasGround(spot) ? spot : null;
    }

    private static boolean isSolid(Location at) {
        Block block = at.getBlock();
        return !block.isPassable() && block.getType().isSolid();
    }

    /** Whether any block or fluid is below. */
    private static boolean hasGround(Location at) {
        World world = at.getWorld();
        double depth = at.getY() - world.getMinHeight();
        if (depth <= 0) return false;
        RayTraceResult below = world.rayTraceBlocks(at, new Vector(0, -1, 0), depth, FluidCollisionMode.ALWAYS, true);
        return below != null && below.getHitBlock() != null;
    }
}
