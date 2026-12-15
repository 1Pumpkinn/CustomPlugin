package net.rose.customPlugin.crate.animation;

import net.rose.customPlugin.crate.Crate;
import net.rose.customPlugin.crate.CrateReward;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;

/** Rewards sit in a ring and an enchant glint runs around it, slowing down until it lands on the prize. */
public final class WheelAnimation implements CrateAnimation {

    /** The ring, clockwise from the top left: row 1, down the right side, row 3 backwards, up the left side. */
    private static final int[] RING = {10, 11, 12, 13, 14, 15, 16, 25, 34, 33, 32, 31, 30, 29, 28, 19};

    @Override
    public String id() {
        return "wheel";
    }

    @Override
    public String description() {
        return "An enchant glint circles a ring of rewards and lands on the prize.";
    }

    @Override
    public int size() {
        return 45;
    }

    @Override
    public void layout(Inventory inventory) {
        Gui.fill(inventory, Gui.pane(Material.BLACK_STAINED_GLASS_PANE));
    }

    @Override
    public Frames plan(Crate crate, CrateReward winner, int steps) {
        CrateReward[] ring = new CrateReward[RING.length];
        for (int i = 0; i < ring.length; i++) ring[i] = crate.pick();
        ring[steps % ring.length] = winner; // the marker is on this slot at the last step
        return (inventory, step) -> {
            int cursor = step % ring.length;
            for (int i = 0; i < ring.length; i++) {
                var item = ring[i].item();
                inventory.setItem(RING[i], i == cursor ? Gui.glowing(item) : item);
            }
        };
    }
}
