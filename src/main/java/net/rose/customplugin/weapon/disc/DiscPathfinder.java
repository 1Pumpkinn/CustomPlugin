package net.rose.customplugin.weapon.disc;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Disc collision and pathfinding: {@link #sweep} is a width-aware raycast, {@link #findPath} is A* over open
 * block cells.
 */
public final class DiscPathfinder {
    /** Caps search cost. */
    private static final int MAX_NODES = 3000;
    /** Max search distance in cells. */
    private static final int MAX_RADIUS = 40;
    /** Corner ray offset (disc is 0.6 wide). */
    private static final double HALF_WIDTH = 0.25;

    private static final double[][] CORNERS = {
        {HALF_WIDTH, HALF_WIDTH}, {HALF_WIDTH, -HALF_WIDTH},
        {-HALF_WIDTH, HALF_WIDTH}, {-HALF_WIDTH, -HALF_WIDTH}
    };
    /** Actual disc half-width (0.6 x 0.2 x 0.6). */
    private static final double BOX_HALF_WIDTH = 0.3;
    private static final double BOX_HALF_HEIGHT = 0.1;
    /** Shrink so touching a surface isn't a collision. */
    private static final double BOX_SHRINK = 1.0E-3;
    /** Cells to search for a free spot when stuck in blocks. */
    private static final int FREE_SEARCH_RADIUS = 2;

    private static final int[][] DIRS = {
        {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    private DiscPathfinder() {}

    /** Block hit, with the disc centre's stopping position. */
    public record Hit(Vector position, BlockFace face, Block block) {}

    private record Cell(int x, int y, int z) {
        static Cell of(Vector v) {
            return new Cell((int) Math.floor(v.getX()), (int) Math.floor(v.getY()), (int) Math.floor(v.getZ()));
        }

        Cell offset(int dx, int dy, int dz) {
            return new Cell(x + dx, y + dy, z + dz);
        }

        Vector centre() {
            return new Vector(x + 0.5, y + 0.5, z + 0.5);
        }

        int manhattan(Cell other) {
            return Math.abs(x - other.x) + Math.abs(y - other.y) + Math.abs(z - other.z);
        }
    }

    private record Entry(Cell cell, double f) {}

    /** Whether the disc fits in this cell. */
    static boolean isFree(World world, Vector pos) {
        return isFree(world, Cell.of(pos));
    }

    private static boolean isFree(World world, Cell cell) {
        return !collides(world, boxAt(cell.centre()));
    }

    /** Whether the disc can fly straight between adjacent cells. */
    private static boolean canMove(World world, Cell from, Cell to) {
        BoundingBox swept = boxAt(from.centre()).union(boxAt(to.centre()));
        return !collides(world, swept);
    }

    private static BoundingBox boxAt(Vector centre) {
        return new BoundingBox(
                centre.getX() - BOX_HALF_WIDTH, centre.getY() - BOX_HALF_HEIGHT, centre.getZ() - BOX_HALF_WIDTH,
                centre.getX() + BOX_HALF_WIDTH, centre.getY() + BOX_HALF_HEIGHT, centre.getZ() + BOX_HALF_WIDTH);
    }

    private static boolean isLoaded(World world, int x, int y, int z) {
        if (y < world.getMinHeight() || y >= world.getMaxHeight()) return false;
        return world.isChunkLoaded(x >> 4, z >> 4);
    }

    /** Tests real collision shapes (open doors, carpet etc. aren't full blocks). Unloaded counts as solid. */
    private static boolean collides(World world, BoundingBox box) {
        double s = BOX_SHRINK;
        BoundingBox b =
                new BoundingBox(
                        box.getMinX() + s, box.getMinY() + s, box.getMinZ() + s,
                        box.getMaxX() - s, box.getMaxY() - s, box.getMaxZ() - s);
        for (int x = (int) Math.floor(b.getMinX()); x <= (int) Math.floor(b.getMaxX()); x++) {
            for (int y = (int) Math.floor(b.getMinY()); y <= (int) Math.floor(b.getMaxY()); y++) {
                for (int z = (int) Math.floor(b.getMinZ()); z <= (int) Math.floor(b.getMaxZ()); z++) {
                    if (!isLoaded(world, x, y, z)) return true;
                    Block block = world.getBlockAt(x, y, z);
                    if (block.isPassable()) continue;
                    for (BoundingBox part : block.getCollisionShape().getBoundingBoxes()) {
                        if (part.shift(x, y, z).overlaps(b)) return true;
                    }
                }
            }
        }
        return false;
    }

    /** Whether a point is inside a collision shape or unloaded. */
    public static boolean pointBlocked(World world, Vector point) {
        int x = (int) Math.floor(point.getX());
        int y = (int) Math.floor(point.getY());
        int z = (int) Math.floor(point.getZ());
        if (!isLoaded(world, x, y, z)) return true;
        Block block = world.getBlockAt(x, y, z);
        if (block.isPassable()) return false;
        for (BoundingBox part : block.getCollisionShape().getBoundingBoxes()) {
            if (part.shift(x, y, z).contains(point.getX(), point.getY(), point.getZ())) return true;
        }
        return false;
    }

    /** Nearest block hit along the path, or null if clear. */
    public static Hit sweep(World world, Vector from, Vector to) {
        Hit nearest = clip(world, from, to, new Vector());
        double nearestDist = nearest == null ? Double.MAX_VALUE : from.distanceSquared(nearest.position());

        for (double[] corner : CORNERS) {
            Vector offset = new Vector(corner[0], 0.0, corner[1]);
            Vector start = from.clone().add(offset);
            if (pointBlocked(world, start)) {
                // ignore corners already touching, so they don't pin the disc
                continue;
            }
            Hit hit = clip(world, start, to.clone().add(offset), offset);
            if (hit == null) continue;
            double dist = from.distanceSquared(hit.position());
            if (dist < nearestDist) {
                nearestDist = dist;
                nearest = hit;
            }
        }
        return nearest;
    }

    /** Single ray, ignores disc width. */
    public static boolean lineClear(World world, Vector from, Vector to) {
        return clip(world, from, to, new Vector()) == null;
    }

    /** Centre of this or a neighbouring free cell, or null. */
    public static Vector freeCentre(World world, Vector pos) {
        Cell cell = nearestFree(world, Cell.of(pos));
        return cell == null ? null : cell.centre();
    }

    private static Hit clip(World world, Vector from, Vector to, Vector offset) {
        Vector delta = to.clone().subtract(from);
        double length = delta.length();
        if (length < 1.0E-6) return null;
        Vector direction = delta.clone().multiply(1.0 / length);
        RayTraceResult result =
                world.rayTraceBlocks(
                        new Location(world, from.getX(), from.getY(), from.getZ()),
                        direction,
                        length,
                        FluidCollisionMode.NEVER,
                        true);
        if (result == null || result.getHitBlock() == null) return null;
        BlockFace face = result.getHitBlockFace();
        if (face == null) face = faceAgainst(direction);
        Vector position = result.getHitPosition().clone().subtract(offset);
        return new Hit(position, face, result.getHitBlock());
    }

    /** Face opposing the movement, for rays starting inside a block. */
    private static BlockFace faceAgainst(Vector direction) {
        double ax = Math.abs(direction.getX());
        double ay = Math.abs(direction.getY());
        double az = Math.abs(direction.getZ());
        if (ax >= ay && ax >= az) return direction.getX() > 0 ? BlockFace.WEST : BlockFace.EAST;
        if (ay >= az) return direction.getY() > 0 ? BlockFace.DOWN : BlockFace.UP;
        return direction.getZ() > 0 ? BlockFace.NORTH : BlockFace.SOUTH;
    }

    private static Cell nearestFree(World world, Cell cell) {
        if (isFree(world, cell)) return cell;
        Cell best = null;
        int bestDist = Integer.MAX_VALUE;
        for (int dx = -FREE_SEARCH_RADIUS; dx <= FREE_SEARCH_RADIUS; dx++) {
            for (int dy = -FREE_SEARCH_RADIUS; dy <= FREE_SEARCH_RADIUS; dy++) {
                for (int dz = -FREE_SEARCH_RADIUS; dz <= FREE_SEARCH_RADIUS; dz++) {
                    int dist = dx * dx + dy * dy + dz * dz;
                    if (dist == 0 || dist >= bestDist) continue;
                    Cell next = cell.offset(dx, dy, dz);
                    if (isFree(world, next)) {
                        best = next;
                        bestDist = dist;
                    }
                }
            }
        }
        return best;
    }

    /**
     * A* through free cells. Returns waypoints (excluding start) or null. If the node budget runs out, returns a
     * path to the closest cell reached.
     */
    public static List<Vector> findPath(World world, Vector startPos, Vector goalPos) {
        Cell start = nearestFree(world, Cell.of(startPos));
        Cell goal = nearestFree(world, Cell.of(goalPos));
        if (start == null || goal == null) return null;
        if (start.equals(goal)) return new ArrayList<>(List.of(goal.centre()));

        PriorityQueue<Entry> open = new PriorityQueue<>((a, b) -> Double.compare(a.f(), b.f()));
        Map<Cell, Double> gScore = new HashMap<>();
        Map<Cell, Cell> parent = new HashMap<>();
        Set<Cell> closed = new HashSet<>();

        gScore.put(start, 0.0);
        open.add(new Entry(start, start.manhattan(goal)));

        Cell best = start;
        int bestH = start.manhattan(goal);
        int expanded = 0;

        while (!open.isEmpty() && expanded < MAX_NODES) {
            Cell current = open.poll().cell();
            if (!closed.add(current)) continue;
            if (current.equals(goal)) {
                best = goal;
                break;
            }
            expanded++;
            int h = current.manhattan(goal);
            if (h < bestH) {
                bestH = h;
                best = current;
            }
            double g = gScore.get(current);
            for (int[] d : DIRS) {
                Cell next = current.offset(d[0], d[1], d[2]);
                if (closed.contains(next)) continue;
                if (Math.abs(next.x() - start.x()) > MAX_RADIUS
                        || Math.abs(next.y() - start.y()) > MAX_RADIUS
                        || Math.abs(next.z() - start.z()) > MAX_RADIUS) {
                    continue;
                }
                if (!canMove(world, current, next)) continue;
                double ng = g + 1.0;
                Double old = gScore.get(next);
                if (old != null && old <= ng) continue;
                gScore.put(next, ng);
                parent.put(next, current);
                open.add(new Entry(next, ng + next.manhattan(goal)));
            }
        }

        if (best.equals(start)) return null;
        List<Vector> path = new ArrayList<>();
        Cell cell = best;
        while (!cell.equals(start)) {
            path.add(cell.centre());
            Cell p = parent.get(cell);
            if (p == null) break;
            cell = p;
        }
        Collections.reverse(path);
        return path;
    }
}
