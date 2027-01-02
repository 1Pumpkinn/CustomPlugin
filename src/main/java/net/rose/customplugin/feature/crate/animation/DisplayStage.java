package net.rose.customplugin.feature.crate.animation;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * The display entities of one opening. They are only shown to the opening player and are never saved. All of them sit
 * on one point above the crate and are placed by their translation, which turns with the billboard: x is always
 * sideways and y up from where the player is looking, whichever side of the crate they stand on.
 */
public final class DisplayStage {

    private final JavaPlugin plugin;
    private final Player viewer;
    private final Location anchor;
    private final List<Display> spawned = new ArrayList<>();
    private TextDisplay label;

    /** {@code crateCenter} is the middle of the crate block. */
    public DisplayStage(JavaPlugin plugin, Player viewer, Location crateCenter) {
        this.plugin = plugin;
        this.viewer = viewer;
        this.anchor = crateCenter.clone().add(0, 0.5, 0); // top of the block
        this.anchor.setYaw(0);
        this.anchor.setPitch(0);
    }

    ItemDisplay item(ItemStack item, float x, float y, float scale) {
        ItemDisplay made = anchor.getWorld().spawn(anchor, ItemDisplay.class, display -> {
            prepare(display);
            display.setItemStack(item);
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            display.setTransformation(transform(x, y, scale));
        });
        return show(made);
    }

    /** Slides and resizes an item over {@code ticks} ticks; 0 makes it jump. */
    void move(Display display, float x, float y, float scale, int ticks) {
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(ticks);
        display.setTransformation(transform(x, y, scale));
    }

    /** The text above the animation: the name of the reward in the spotlight, with an arrow under it. */
    void label(ItemStack item, float y, boolean won) {
        if (label == null) {
            label = show(anchor.getWorld().spawn(anchor, TextDisplay.class, display -> {
                prepare(display);
                display.setShadowed(true);
                display.setDefaultBackground(false);
                display.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                display.setTransformation(transform(0, y, 1.1f));
            }));
        }
        label.text(name(item).append(Component.newline())
                .append(Component.text("\u25BC", won ? NamedTextColor.GREEN : NamedTextColor.YELLOW)));
    }

    /** Takes every entity of this opening away. */
    public void remove() {
        for (Display display : spawned) display.remove();
        spawned.clear();
        label = null;
    }

    private void prepare(Display display) {
        display.setVisibleByDefault(false);
        display.setPersistent(false);
        display.setBillboard(Display.Billboard.VERTICAL);
        display.setBrightness(new Display.Brightness(15, 15));
    }

    private <T extends Display> T show(T display) {
        spawned.add(display);
        viewer.showEntity(plugin, display);
        return display;
    }

    private static Transformation transform(float x, float y, float scale) {
        return new Transformation(new Vector3f(x, y, 0), new Quaternionf(), new Vector3f(scale, scale, scale),
                new Quaternionf());
    }

    private static Component name(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        Component name = meta != null && meta.hasDisplayName() && meta.displayName() != null
                ? meta.displayName()
                : Component.translatable(item.getType().translationKey());
        if (item.getAmount() > 1) name = name.append(Component.text(" x" + item.getAmount(), NamedTextColor.GRAY));
        return name;
    }
}
