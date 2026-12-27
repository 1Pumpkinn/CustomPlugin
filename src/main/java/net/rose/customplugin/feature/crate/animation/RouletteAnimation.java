package net.rose.customplugin.feature.crate.animation;

import net.rose.customplugin.feature.crate.Crate;
import net.rose.customplugin.feature.crate.CrateReward;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** A row of rewards scrolls sideways and slows down until the prize stops under the pointer. */
public final class RouletteAnimation implements CrateAnimation {

    private static final int STRIP_SLOT_START = 9;
    private static final int STRIP_WIDTH = 9;
    private static final int STRIP_CENTER = 4;

    @Override
    public String id() {
        return "roulette";
    }

    @Override
    public String description() {
        return "A row of rewards scrolls past and stops on the prize.";
    }

    @Override
    public int size() {
        return 27;
    }

    @Override
    public void layout(Inventory inventory) {
        Gui.fill(inventory, Gui.pane(Material.BLACK_STAINED_GLASS_PANE));
        ItemStack pointer = Gui.pane(Material.LIME_STAINED_GLASS_PANE);
        inventory.setItem(STRIP_CENTER, pointer);
        inventory.setItem(STRIP_SLOT_START + STRIP_WIDTH + STRIP_CENTER, pointer);
    }

    @Override
    public Frames plan(Crate crate, CrateReward winner, int steps) {
        // The strip scrolls one reward per step; at the last step the winner sits in the middle slot.
        List<ItemStack> strip = new ArrayList<>();
        int total = steps + STRIP_WIDTH;
        for (int i = 0; i < total; i++) strip.add(crate.displayItem(i == steps + STRIP_CENTER ? winner : crate.pick()));
        return (inventory, step) -> {
            for (int i = 0; i < STRIP_WIDTH; i++) {
                inventory.setItem(STRIP_SLOT_START + i, strip.get(step + i).clone());
            }
        };
    }
}
