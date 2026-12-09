package net.rose.customPlugin.weapon.gingerbreadshield;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/** Finds the floor under a spot, for things that have to sit on the ground. */
final class Ground {

    private static final double SEARCH_UP = 1.5;
    private static final double SEARCH_DOWN = 4.0;
    private static final double MAX_STEP_UP = 1.01;

    private Ground() {
    }

    /** The Y of the floor under {@code at}, looking from just above {@code referenceY}; {@code referenceY} if none. */
    static double y(Location at, double referenceY) {
        Location from = at.clone();
        from.setY(referenceY + SEARCH_UP);
        RayTraceResult hit = from.getWorld().rayTraceBlocks(from, new Vector(0, -1, 0), SEARCH_DOWN + SEARCH_UP,
                FluidCollisionMode.NEVER, true);
        if (hit == null) return referenceY;
        double y = hit.getHitPosition().getY();
        return y > referenceY + MAX_STEP_UP ? referenceY : y;
    }
}
