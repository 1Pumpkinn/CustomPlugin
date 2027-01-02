package net.rose.customplugin.feature.crate.animation;

import net.rose.customplugin.feature.crate.Crate;
import net.rose.customplugin.feature.crate.CrateReward;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;

/** One big item flicks through the rewards above the crate. */
public final class SingleDisplayAnimation implements DisplayAnimation {

    private static final float HEIGHT = 1.1f;

    @Override
    public String id() {
        return "single";
    }

    @Override
    public String description() {
        return "One big item flicks through the rewards above the crate.";
    }

    @Override
    public Scene plan(DisplayStage stage, Crate crate, CrateReward winner, int steps) {
        ItemStack[] sequence = new ItemStack[steps + 1];
        for (int i = 0; i < steps; i++) sequence[i] = crate.displayItem(crate.pick());
        sequence[steps] = crate.displayItem(winner);
        ItemDisplay shown = stage.item(sequence[0], 0, HEIGHT, 1.4f);

        return (step, ticks) -> {
            boolean won = step >= steps;
            shown.setItemStack(sequence[step]);
            if (won) {
                shown.setGlowing(true);
                stage.move(shown, 0, HEIGHT + 0.3f, 2.0f, 8);
            }
            stage.label(sequence[step], HEIGHT + 1.45f, won);
        };
    }
}
