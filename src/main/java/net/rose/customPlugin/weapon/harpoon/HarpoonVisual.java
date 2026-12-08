package net.rose.customPlugin.weapon.harpoon;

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
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Draws a thrown Harpoon with the real harpoon model instead of the vanilla trident entity model, which a resource
 * pack cannot change. The trident entity still does the flying, the hitting and the damage, but it is hidden from
 * every player, and an item display with the harpoon model follows it and points along its flight.
 */
public final class HarpoonVisual {

    /** The model name in the resource pack: assets/customplugin/items/harpoon.json. */
    private static final String MODEL_KEY = "harpoon";

    /**
     * Where the tip of the harpoon is in its own model space, in blocks from the middle of the model: the blade of
     * harpoon.json ends at z=-12.3 and y=-3 (pixels), and the middle of the model is 8,8,8. The display is shifted so
     * this point sits exactly on the trident entity, which is where hits are detected. If the harpoon seems to
     * fly too far ahead of or behind where it hits, change this.
     */
    private static final Vector3f MODEL_TIP = new Vector3f(0f, -0.69f, -1.27f);

    /** An item display always turns the model half a circle before drawing it, so the model's -Z ends up facing +Z, the way the entity looks. */
    private static final Quaternionf ITEM_DISPLAY_FLIP = new Quaternionf().rotationY((float) Math.PI);

    /**
     * Extra turn on top of that. None is needed: the blade, at -Z in the model, then points where the entity looks,
     * which is the way the trident flies. If the harpoon ever flies handle first, set this to a half turn
     * ({@code new Quaternionf().rotationY((float) Math.PI)}).
     */
    private static final Quaternionf MODEL_TURN = new Quaternionf();

    private static final float SCALE = 1.0f;

    /** Length of the harpoon from its tip to the back of the shaft, in blocks (z -12.3 to 29.25 pixels in harpoon.json). */
    private static final double LENGTH = 2.6;

    private static final class Active {
        private final ItemDisplay display;
        private Vector facing;
        private BukkitTask task;

        private Active(ItemDisplay display, Vector facing) {
            this.display = display;
            this.facing = facing;
        }
    }

    private final JavaPlugin plugin;
    private final Map<UUID, Active> active = new HashMap<>(); // keyed by the trident entity

    public HarpoonVisual(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Hides the thrown trident and shows the harpoon model in its place, until the trident is gone. */
    public void attach(Trident trident) {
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
            // NONE falls through to the real 3D model in items/harpoon.json.
            spawned.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            spawned.setTransformation(transform());
            spawned.setBrightness(new Display.Brightness(15, 15));
            spawned.setTeleportDuration(1);
            spawned.setShadowRadius(0f);
            spawned.setPersistent(false);
            spawned.setInvulnerable(true);
        });

        Active entry = new Active(display, direction);
        entry.task = new BukkitRunnable() {
            @Override
            public void run() {
                if (!trident.isValid() || !display.isValid() || !display.getWorld().equals(trident.getWorld())) {
                    detach(trident);
                    return;
                }

                // A harpoon stuck in the ground has no velocity: it keeps pointing the way it went in.
                Vector velocity = trident.getVelocity();
                if (velocity.lengthSquared() > 1.0e-4) entry.facing = velocity.clone().normalize();

                Location at = trident.getLocation();
                at.setDirection(entry.facing);
                display.teleport(at);
            }
        }.runTaskTimer(plugin, 1L, 1L);

        active.put(trident.getUniqueId(), entry);
    }

    /** Removes the model that follows this trident, if it has one. */
    public void detach(Trident trident) {
        Active entry = active.remove(trident.getUniqueId());
        if (entry == null) return;
        entry.task.cancel();
        if (entry.display.isValid()) entry.display.remove();
    }

    /** The back end of the shaft, where the chain attaches; the trident's own position if it has no model. */
    public Location tail(Trident trident) {
        Location at = trident.getLocation();
        Active entry = active.get(trident.getUniqueId());
        if (entry == null) return at;
        return at.subtract(entry.facing.clone().multiply(LENGTH));
    }

    /** Removes every harpoon model; call from onDisable. */
    public void removeAll() {
        for (Active entry : new ArrayList<>(active.values())) {
            entry.task.cancel();
            if (entry.display.isValid()) entry.display.remove();
        }
        active.clear();
    }

    /** Applies the extra turn and moves the model so its tip is on the entity. */
    private static Transformation transform() {
        Vector3f tip = new Vector3f(MODEL_TIP).mul(SCALE).rotate(ITEM_DISPLAY_FLIP).rotate(MODEL_TURN);
        Vector3f offset = tip.negate();
        return new Transformation(offset, new Quaternionf(MODEL_TURN),
                new Vector3f(SCALE, SCALE, SCALE), new Quaternionf());
    }
}
