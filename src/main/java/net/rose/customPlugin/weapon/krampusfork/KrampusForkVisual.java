package net.rose.customPlugin.weapon.krampusfork;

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

/**
 * Draws a thrown Krampus Fork with the real fork model instead of the vanilla trident entity model, which a resource
 * pack cannot change. The trident entity keeps doing everything (flying, gravity, hitting, damage, sticking in
 * blocks, Loyalty, being picked up), so it has exactly a trident's physics; it is only hidden from every player,
 * and an item display with the fork model follows it and points along its flight.
 */
final class KrampusForkVisual {

    /** The model name in the resource pack: assets/customplugin/items/krampus_fork.json. */
    private static final String MODEL_KEY = "krampus_fork";

    /**
     * Where the tip of the fork is in its own model space, in blocks from the middle of the model (8,8,8): the
     * middle spike of krampus_fork.json ends at y=30 pixels, straight above the shaft. The display is shifted so
     * this point sits exactly on the trident entity, which is where hits are detected. If the fork seems to fly
     * ahead of or behind where it hits, change this.
     */
    private static final Vector3f MODEL_TIP = new Vector3f(0f, 1.375f, 0f);

    /** An item display always turns the model half a circle before drawing it. */
    private static final Quaternionf ITEM_DISPLAY_FLIP = new Quaternionf().rotationY((float) Math.PI);

    /**
     * The fork's tip is at +Y in its model, while the entity looks along +Z (the way the trident flies), so the
     * model is tipped a quarter turn forward, then rolled a quarter turn around its flight line so it flies on its
     * side (the tines one above the other). If the fork ever flies handle first, tip it the other way
     * ({@code -Math.PI / 2}); roll it the other way with {@code -Math.PI / 2} on the second turn.
     */
    private static final Quaternionf MODEL_TURN = new Quaternionf()
            .rotationZ((float) (Math.PI / 2))
            .mul(new Quaternionf().rotationX((float) (Math.PI / 2)));

    /** How big the fork is drawn compared to the model (1 = the model's own size). */
    private static final float SCALE = 1.5f;

    /** Below this speed (squared) the trident is not really flying, so the fork keeps pointing the way it was going. */
    private static final double MIN_FLIGHT_SPEED_SQUARED = 0.04;

    /**
     * Points of the fork that must not end up inside the block it is stuck in, in the model's own pixels (the
     * middle of the model is 8,8,8): x, y, z, and how far into the block the point may sink. The tip may sink a
     * little, so the fork looks stuck in the ground; the wide head, the prongs and the end of the shaft may not.
     */
    private static final float[][] HULL = {
            {8f, 30f, 8f, 0.3f},       // tip of the middle spike
            {2.5f, 22f, 8f, 0f},       // outer edge of the left prong
            {13.5f, 22f, 8f, 0f},      // outer edge of the right prong
            {5.3f, 28.4f, 8f, 0f},     // top of the left prong
            {10.7f, 28.4f, 8f, 0f},    // top of the right prong
            {8f, 18f, 8f, 0f},         // where the prongs join the shaft
            {8f, -11.2f, 8f, 0f},      // end of the shaft
    };

    /** The fork is lifted this far past touching the surface, so it does not flicker against the block. */
    private static final double SURFACE_GAP = 0.02;

    private static final class Active {
        private final Trident trident;
        private final ItemDisplay display;
        private Vector facing;
        private BukkitTask task;
        /** Once stuck: the lift along the surface normal that keeps the fork out of the block (0 if none needed). */
        private Vector lift = new Vector();
        private boolean probed;

        private Active(Trident trident, ItemDisplay display, Vector facing) {
            this.trident = trident;
            this.display = display;
            this.facing = facing;
        }
    }

    private final JavaPlugin plugin;
    private final Map<UUID, Active> active = new HashMap<>(); // keyed by the trident entity

    KrampusForkVisual(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    boolean isAttached(Trident trident) {
        return active.containsKey(trident.getUniqueId());
    }

    /** Hides the thrown trident and shows the fork model in its place, until the trident is gone. */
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
            // NONE falls through to the real 3D model in items/krampus_fork.json.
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

                // A fork stuck in a block, or bouncing off what it hit, keeps the direction it was flying in.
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
                    entry.probed = false; // pulled out or the block is gone: it is flying again
                    entry.lift = new Vector();
                }
                display.teleport(at);
            }
        }.runTaskTimer(plugin, 1L, 1L);

        active.put(trident.getUniqueId(), entry);
    }

    /** Removes the model that follows this trident, if it has one, and shows the trident again if it is still there. */
    void detach(Trident trident) {
        Active entry = active.remove(trident.getUniqueId());
        if (entry == null) return;
        entry.task.cancel();
        if (entry.display.isValid()) entry.display.remove();
        if (trident.isValid()) trident.setVisibleByDefault(true);
    }

    /** Removes every fork model and shows their tridents again; call from onDisable. */
    void removeAll() {
        for (Active entry : new ArrayList<>(active.values())) {
            entry.task.cancel();
            if (entry.display.isValid()) entry.display.remove();
            if (entry.trident.isValid()) entry.trident.setVisibleByDefault(true);
        }
        active.clear();
    }

    /**
     * How far, and which way, to move a fork that is stuck at {@code at} (pointing along {@code facing}) so that
     * none of it is inside the block it hit. The surface is found with a short ray along the flight; the fork is
     * then pushed straight out of that surface until every point in {@link #HULL} is on the air side of it.
     */
    private static Vector liftOutOfBlock(Location at, Vector facing) {
        Vector flight = facing.clone().normalize();
        RayTraceResult hit = at.getWorld().rayTraceBlocks(at.clone().subtract(flight.clone().multiply(0.6)), flight,
                1.2, FluidCollisionMode.NEVER, true);
        if (hit == null || hit.getHitBlockFace() == null) return new Vector();
        Vector normal = hit.getHitBlockFace().getDirection();

        // The display's own axes: +Z is the way it looks, +X is sideways, +Y is up from that.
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

    /** Where the model is shifted to, so its tip is on the entity. */
    private static Vector3f offset() {
        Vector3f tip = new Vector3f(MODEL_TIP).mul(SCALE).rotate(ITEM_DISPLAY_FLIP).rotate(MODEL_TURN);
        return tip.negate();
    }

    /** Applies the turns and the scale, and moves the model so its tip is on the entity. */
    private static Transformation transform() {
        return new Transformation(offset(), new Quaternionf(MODEL_TURN),
                new Vector3f(SCALE, SCALE, SCALE), new Quaternionf());
    }
}
