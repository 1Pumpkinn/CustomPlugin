package net.rose.customplugin.weapon.krampusfork;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Trident;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Hides the thrown trident and shows the fork model following it. The trident still handles physics and hits. */
final class KrampusForkVisual {

    /** assets/customplugin/items/krampus_fork.json */
    private static final String MODEL_KEY = "krampus_fork";

    /**
     * Tip offset from model centre in blocks, so it lines up with the hit point. Adjust if it looks ahead or behind
     * the hits.
     */
    private static final Vector3f MODEL_TIP = new Vector3f(0f, 1.375f, 0f);

    /** Item displays flip models 180°. */
    private static final Quaternionf ITEM_DISPLAY_FLIP = new Quaternionf().rotationY((float) Math.PI);

    /**
     * Tips the model forward and rolls it on its side. Use {@code -Math.PI / 2} on the first turn if it flies handle
     * first, or on the second to roll the other way.
     */
    private static final Quaternionf MODEL_TURN = new Quaternionf()
            .rotationZ((float) (Math.PI / 2))
            .mul(new Quaternionf().rotationX((float) (Math.PI / 2)));

    /** Model scale. */
    private static final float SCALE = 1.5f;

    /** Below this squared speed, keep the last direction. */
    private static final double MIN_FLIGHT_SPEED_SQUARED = 0.04;

    /** Points kept out of blocks, in model pixels: x, y, z, allowed sink depth. */
    private static final float[][] HULL = {
            {8f, 30f, 8f, 0.3f},       // middle tip
            {2.5f, 22f, 8f, 0f},       // left prong edge
            {13.5f, 22f, 8f, 0f},      // right prong edge
            {5.3f, 28.4f, 8f, 0f},     // left prong top
            {10.7f, 28.4f, 8f, 0f},    // right prong top
            {8f, 18f, 8f, 0f},         // prong base
            {8f, -11.2f, 8f, 0f},      // shaft end
    };

    /** Small gap to avoid flicker. */
    private static final double SURFACE_GAP = 0.02;

    private static final class Active {
        private final Trident trident;
        private final ItemDisplay display;
        private Vector facing;
        private BukkitTask task;
        /** Offset that keeps a stuck fork out of the block. */
        private Vector lift = new Vector();
        private boolean probed;

        private Active(Trident trident, ItemDisplay display, Vector facing) {
            this.trident = trident;
            this.display = display;
            this.facing = facing;
        }
    }

    private final JavaPlugin plugin;
    private final Map<UUID, Active> active = new HashMap<>(); // keyed by trident

    KrampusForkVisual(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    boolean isAttached(Trident trident) {
        return active.containsKey(trident.getUniqueId());
    }

    /** Swaps the trident's look for the fork model. */
    void attach(Trident trident) {
        detach(trident);
        trident.setVisibleByDefault(false);

        ItemStack item = new ItemStack(Material.TRIDENT);
        item.editMeta(meta -> meta.setItemModel(new NamespacedKey(plugin, MODEL_KEY)));

        Location start = trident.getLocation();
        Vector first = trident.getVelocity();
        Vector direction = first.lengthSquared() > 1.0e-4 ? first.clone().normalize() : start.getDirection();
        start.setDirection(direction);

        ItemDisplay display = trident.getWorld().spawn(start, ItemDisplay.class, spawned -> {
            spawned.setItemStack(item);
            // NONE uses the raw 3D model
            spawned.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            spawned.setTransformation(transform());
            spawned.setBrightness(new Display.Brightness(15, 15));
            spawned.setTeleportDuration(1);
            spawned.setShadowRadius(0f);
            spawned.setPersistent(false);
            spawned.setInvulnerable(true);
        });

        Active entry = new Active(trident, display, direction);
        entry.task = new BukkitRunnable() {
            @Override
            public void run() {
                if (!trident.isValid() || !display.isValid() || !display.getWorld().equals(trident.getWorld())) {
                    detach(trident);
                    return;
                }

                // stuck or deflected forks keep their direction
                Vector velocity = trident.getVelocity();
                if (!trident.isInBlock() && velocity.lengthSquared() > MIN_FLIGHT_SPEED_SQUARED) {
                    entry.facing = velocity.clone().normalize();
                }

                Location at = trident.getLocation();
                at.setDirection(entry.facing);
                if (trident.isInBlock()) {
                    if (!entry.probed) {
                        entry.probed = true;
                        entry.lift = liftOutOfBlock(at, entry.facing);
                    }
                    at.add(entry.lift);
                } else if (entry.probed) {
                    entry.probed = false; // flying again
                    entry.lift = new Vector();
                }
                display.teleport(at);
            }
        }.runTaskTimer(plugin, 1L, 1L);

        active.put(trident.getUniqueId(), entry);
    }

    /** Removes the model and unhides the trident. */
    void detach(Trident trident) {
        Active entry = active.remove(trident.getUniqueId());
        if (entry == null) return;
        entry.task.cancel();
        if (entry.display.isValid()) entry.display.remove();
        if (trident.isValid()) trident.setVisibleByDefault(true);
    }

    /** Removes all models on disable. */
    void removeAll() {
        for (Active entry : new ArrayList<>(active.values())) {
            entry.task.cancel();
            if (entry.display.isValid()) entry.display.remove();
            if (entry.trident.isValid()) entry.trident.setVisibleByDefault(true);
        }
        active.clear();
    }

    /** Offset that pushes a stuck fork out of the surface until every {@link #HULL} point is clear. */
    private static Vector liftOutOfBlock(Location at, Vector facing) {
        Vector flight = facing.clone().normalize();
        RayTraceResult hit = at.getWorld().rayTraceBlocks(at.clone().subtract(flight.clone().multiply(0.6)), flight,
                1.2, FluidCollisionMode.NEVER, true);
        if (hit == null || hit.getHitBlockFace() == null) return new Vector();
        Vector normal = hit.getHitBlockFace().getDirection();

        // display axes: +Z forward, +X side, +Y up
        Vector forward = flight;
        Vector side = new Vector(0, 1, 0).crossProduct(forward);
        if (side.lengthSquared() < 1.0e-6) side = new Vector(1, 0, 0);
        else side.normalize();
        Vector up = forward.clone().crossProduct(side);

        Vector3f offset = offset();
        double lift = 0;
        for (float[] point : HULL) {
            Vector3f v = new Vector3f((point[0] - 8f) / 16f, (point[1] - 8f) / 16f, (point[2] - 8f) / 16f)
                    .rotate(ITEM_DISPLAY_FLIP).mul(SCALE).rotate(MODEL_TURN).add(offset);
            Vector world = side.clone().multiply(v.x).add(up.clone().multiply(v.y)).add(forward.clone().multiply(v.z));
            lift = Math.max(lift, -world.dot(normal) - point[3]);
        }
        if (lift <= 0) return new Vector();
        return normal.multiply(Math.min(lift + SURFACE_GAP, 2.0));
    }

    /** Model offset so the tip is on the entity. */
    private static Vector3f offset() {
        Vector3f tip = new Vector3f(MODEL_TIP).mul(SCALE).rotate(ITEM_DISPLAY_FLIP).rotate(MODEL_TURN);
        return tip.negate();
    }

    /** Rotates, scales and offsets the model. */
    private static Transformation transform() {
        return new Transformation(offset(), new Quaternionf(MODEL_TURN),
                new Vector3f(SCALE, SCALE, SCALE), new Quaternionf());
    }
}
