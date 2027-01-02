package net.rose.customplugin.feature.crate.animation;

import net.rose.customplugin.feature.crate.Crate;
import net.rose.customplugin.feature.crate.CrateReward;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;

/** A row of items scrolls above the crate and stops on the prize. */
public final class RowDisplayAnimation implements DisplayAnimation {

    private static final int WIDTH = 5;
    private static final int MIDDLE = 2;
    private static final float SPACING = 1.1f;
    private static final float HEIGHT = 1.1f;

    @Override
    public String id() {
        return "row";
    }

    @Override
    public String description() {
        return "A row of items scrolls above the crate and stops on the prize.";
    }

    @Override
    public Scene plan(DisplayStage stage, Crate crate, CrateReward winner, int steps) {
        ItemStack[] strip = new ItemStack[steps + WIDTH];
        for (int i = 0; i < strip.length; i++) {
            strip[i] = crate.displayItem(i == steps + MIDDLE ? winner : crate.pick());
        }
        ItemDisplay[] shown = new ItemDisplay[WIDTH];
        for (int i = 0; i < WIDTH; i++) {
            shown[i] = stage.item(strip[i], (i - MIDDLE) * SPACING, HEIGHT, i == MIDDLE ? 1.1f : 0.8f);
        }

        return (step, ticks) -> {
            boolean won = step >= steps;
            // Each entity keeps its item while it scrolls; the one falling off one end comes back on the other.
            for (int index = step; index < step + WIDTH; index++) {
                ItemDisplay display = shown[index % WIDTH];
                int slot = index - step;
                boolean entering = step > 0 && slot == WIDTH - 1;
                if (entering) display.setItemStack(strip[index]);
                float scale = slot == MIDDLE ? (won ? 1.5f : 1.1f) : (won ? 0f : 0.8f);
                stage.move(display, (slot - MIDDLE) * SPACING, HEIGHT, scale, entering ? 0 : ticks);
            }
            if (won) shown[(step + MIDDLE) % WIDTH].setGlowing(true);
            stage.label(strip[step + MIDDLE], HEIGHT + 0.95f, won);
        };
    }
}
