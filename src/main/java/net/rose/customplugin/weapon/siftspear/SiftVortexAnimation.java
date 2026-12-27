package net.rose.customPlugin.weapon.siftspear;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The released vortex: a blue pixel swirl from the resource pack, laid flat on the ground. The frames
 * ({@code sift_vortex_0..7}) loop the spin, while the display itself scales open and closed.
 */
final class SiftVortexAnimation {

    private static final int FRAMES = 8;
    private static final int OPEN_TICKS = 5;
    private static final int CLOSE_TICKS = 6;
    private static final float SPRITE_PER_BLOCK = 48f / 34f; // the art is about 34 pixels wide on a 48 pixel sprite

    private final ItemStack[] frames = new ItemStack[FRAMES];

    SiftVortexAnimation(JavaPlugin plugin) {
        for (int i = 0; i < FRAMES; i++) {
            ItemStack stack = new ItemStack(Material.PAPER);
            ItemMeta meta = stack.getItemMeta();
            meta.setItemModel(new NamespacedKey(plugin, "sift_vortex_" + i));
            stack.setItemMeta(meta);
            frames[i] = stack;
        }
    }

    ItemDisplay spawn(Location centre) {
        // No yaw or pitch: the transformation alone decides which way the sprite faces.
        Location at = new Location(centre.getWorld(), centre.getX(), centre.getY() + 0.15, centre.getZ());
        return at.getWorld().spawn(at, ItemDisplay.class, display -> {
            display.setPersistent(false);
            display.setItemStack(frames[0]);
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            display.setBrightness(new Display.Brightness(15, 15));
            display.setTransformation(flat(0));
        });
    }

    /** Shows this tick of a vortex lasting {@code duration} ticks. */
    void play(ItemDisplay display, double radius, int tick, int duration) {
        float open = Math.min(1f, (tick + 1f) / OPEN_TICKS);
        float close = Math.min(1f, (float) (duration - tick) / CLOSE_TICKS);
        display.setItemStack(frames[tick % FRAMES]);
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(1);
        display.setTransformation(flat((float) (radius * 2) * SPRITE_PER_BLOCK * open * close));
    }

    private static Transformation flat(float size) {
        return new Transformation(new Vector3f(), new Quaternionf().rotationX((float) (Math.PI / 2)),
                new Vector3f(size, size, 0.05f), new Quaternionf());
    }
}
