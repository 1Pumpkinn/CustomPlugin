package net.rose.customplugin.weapon.harpoon;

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

/** Hides the trident and shows the harpoon model (item display) following it. The trident still handles hits. */
public final class HarpoonVisual {

    /** assets/customplugin/items/harpoon.json */
    private static final String MODEL_KEY = "harpoon";

    /**
     * Tip offset from model centre in blocks, so it lines up with the hit point. Adjust if it looks ahead or behind
     * the hits.
     */
    private static final Vector3f MODEL_TIP = new Vector3f(0f, -0.69f, -1.27f);

    /** Item displays flip models 180°, so -Z faces forward. */
    private static final Quaternionf ITEM_DISPLAY_FLIP = new Quaternionf().rotationY((float) Math.PI);

    /** Extra rotation; use a half turn if it ever flies handle first. */
    private static final Quaternionf MODEL_TURN = new Quaternionf();

    private static final float SCALE = 1.0f;

    /** Tip to tail in blocks. */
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
    private final Map<UUID, Active> active = new HashMap<>(); // keyed by trident

    public HarpoonVisual(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Swaps the trident's look for the harpoon model. */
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
            // NONE uses the raw 3D model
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

                // stuck harpoons keep their angle
                Vector velocity = trident.getVelocity();
                if (velocity.lengthSquared() > 1.0e-4) entry.facing = velocity.clone().normalize();

                Location at = trident.getLocation();
                at.setDirection(entry.facing);
                display.teleport(at);
            }
        }.runTaskTimer(plugin, 1L, 1L);

        active.put(trident.getUniqueId(), entry);
    }

    /** Removes this trident's model. */
    public void detach(Trident trident) {
        Active entry = active.remove(trident.getUniqueId());
        if (entry == null) return;
        entry.task.cancel();
        if (entry.display.isValid()) entry.display.remove();
    }

    /** Lead attach point at the shaft end, or the trident position. */
    public Location tail(Trident trident) {
        Location at = trident.getLocation();
        Active entry = active.get(trident.getUniqueId());
        if (entry == null) return at;
        return at.subtract(entry.facing.clone().multiply(LENGTH));
    }

    /** Removes all models on disable. */
    public void removeAll() {
        for (Active entry : new ArrayList<>(active.values())) {
            entry.task.cancel();
            if (entry.display.isValid()) entry.display.remove();
        }
        active.clear();
    }

    /** Rotates the model and puts its tip on the entity. */
    private static Transformation transform() {
        Vector3f tip = new Vector3f(MODEL_TIP).mul(SCALE).rotate(ITEM_DISPLAY_FLIP).rotate(MODEL_TURN);
        Vector3f offset = tip.negate();
        return new Transformation(offset, new Quaternionf(MODEL_TURN),
                new Vector3f(SCALE, SCALE, SCALE), new Quaternionf());
    }
}
