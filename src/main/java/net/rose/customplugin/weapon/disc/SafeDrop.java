package net.rose.customPlugin.weapon.disc;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * Drops a thrown weapon (a disc or hat) that could not be handed back, without losing it. A disc that ends where it
 * stopped used to be dropped right there, and where that was over a hole with no floor (or the void) the item fell
 * out of the world, and inside a block it could be walled in. This picks a spot that is open and has ground under
 * it, and otherwise falls back to the owner's location and finally the world spawn.
 */
public final class SafeDrop {

    /** How far up the drop spot is moved to get out of a block. */
    private static final int MAX_LIFT = 4;

    private SafeDrop() {
    }

    /**
     * Drops the item at {@code at} if that is a safe spot, else at the owner's location (if they are known and that is
     * safe), else at the spawn of the world. The item is invulnerable, never despawns and does not move.
     *
     * @param owner whoever threw it; may be null or offline (their last location is still used)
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

    /** The spot to use (lifted out of a block if needed), or null if it is out of the world, in a solid block or over the void. */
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

    /** Whether something (a block or a fluid) is below the spot before the bottom of the world. */
    private static boolean hasGround(Location at) {
        World world = at.getWorld();
        double depth = at.getY() - world.getMinHeight();
        if (depth <= 0) return false;
        RayTraceResult below = world.rayTraceBlocks(at, new Vector(0, -1, 0), depth, FluidCollisionMode.ALWAYS, true);
        return below != null && below.getHitBlock() != null;
    }
}
