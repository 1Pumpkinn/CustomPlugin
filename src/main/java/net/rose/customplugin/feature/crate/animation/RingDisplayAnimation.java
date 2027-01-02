package net.rose.customplugin.feature.crate.animation;

import net.rose.customplugin.feature.crate.Crate;
import net.rose.customplugin.feature.crate.CrateReward;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;

/** Items turn in a wheel above the crate and stop with the prize on top. */
public final class RingDisplayAnimation implements DisplayAnimation {

    private static final int COUNT = 8;
    private static final float RADIUS = 1.5f;
    private static final float CENTER_Y = 2.1f;

    @Override
    public String id() {
        return "ring";
    }

    @Override
    public String description() {
        return "Items turn in a wheel above the crate and stop with the prize on top.";
    }

    @Override
    public Scene plan(DisplayStage stage, Crate crate, CrateReward winner, int steps) {
        ItemStack[] items = new ItemStack[COUNT];
        for (int i = 0; i < COUNT; i++) items[i] = crate.displayItem(i == steps % COUNT ? winner : crate.pick());
        ItemDisplay[] shown = new ItemDisplay[COUNT];
        for (int i = 0; i < COUNT; i++) shown[i] = stage.item(items[i], x(i, 0), y(i, 0), 0.8f);

        return (step, ticks) -> {
            boolean won = step >= steps;
            int top = step % COUNT;
            for (int i = 0; i < COUNT; i++) {
                float scale = i == top ? (won ? 1.5f : 1.1f) : (won ? 0f : 0.8f);
                stage.move(shown[i], x(i, step), y(i, step), scale, ticks);
            }
            if (won) shown[top].setGlowing(true);
            stage.label(items[top], CENTER_Y + RADIUS + 0.95f, won);
        };
    }

    // Item i is at the top when step % COUNT == i.
    private static double angle(int i, int step) {
        return Math.PI / 2 + 2 * Math.PI * Math.floorMod(i - step, COUNT) / COUNT;
    }

    private static float x(int i, int step) {
        return (float) (RADIUS * Math.cos(angle(i, step)));
    }

    private static float y(int i, int step) {
        return CENTER_Y + (float) (RADIUS * Math.sin(angle(i, step)));
    }
}
