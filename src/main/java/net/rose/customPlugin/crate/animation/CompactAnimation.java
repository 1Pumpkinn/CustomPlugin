package net.rose.customPlugin.crate.animation;

import net.rose.customPlugin.crate.Crate;
import net.rose.customPlugin.crate.CrateReward;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;

import java.util.ArrayList;
import java.util.List;

/** One slot flicks through rewards inside a frame that changes color, and turns green on the prize. */
public final class CompactAnimation implements CrateAnimation {

    private static final int CENTER = 13;
    private static final int[] FRAME = {3, 4, 5, 12, 14, 21, 22, 23};
    private static final Material[] COLORS = {
            Material.RED_STAINED_GLASS_PANE, Material.ORANGE_STAINED_GLASS_PANE, Material.YELLOW_STAINED_GLASS_PANE,
            Material.CYAN_STAINED_GLASS_PANE, Material.LIGHT_BLUE_STAINED_GLASS_PANE, Material.PURPLE_STAINED_GLASS_PANE
    };

    @Override
    public String id() {
        return "compact";
    }

    @Override
    public String description() {
        return "A single slot flicks through rewards in a color-changing frame.";
    }

    @Override
    public int size() {
        return 27;
    }

    @Override
    public void layout(Inventory inventory) {
        Gui.fill(inventory, Gui.pane(Material.BLACK_STAINED_GLASS_PANE));
    }

    @Override
    public Frames plan(Crate crate, CrateReward winner, int steps) {
        List<CrateReward> sequence = new ArrayList<>();
        for (int i = 0; i < steps; i++) sequence.add(crate.pick());
        sequence.add(winner);
        return (inventory, step) -> {
            inventory.setItem(CENTER, sequence.get(step).item());
            Material color = step >= steps ? Material.LIME_STAINED_GLASS_PANE : COLORS[step % COLORS.length];
            for (int slot : FRAME) inventory.setItem(slot, Gui.pane(color));
        };
    }
}
