package net.rose.customplugin.feature.crate.animation;

import net.rose.customplugin.feature.crate.Crate;
import net.rose.customplugin.feature.crate.CrateReward;
import org.bukkit.inventory.Inventory;

/**
 * One way of showing a crate opening. The prize is already decided; an animation only decides what the screen shows
 * on each step, ending with the prize in the spotlight on the last one. Add new ones in {@link CrateAnimations}.
 */
public interface CrateAnimation {

    /** Lower-case name used in /crate setanimation and crates.yml. */
    String id();

    String description();

    /** Slots in the screen (a multiple of 9). */
    int size();

    /** Draws everything that does not change (background, pointers) once, before the first step. */
    void layout(Inventory inventory);

    /**
     * Prepares an opening: {@code steps} is how many times the screen advances, so the returned frames get steps
     * {@code 0..steps} and the winner has to be what stands out on step {@code steps}.
     */
    Frames plan(Crate crate, CrateReward winner, int steps);

    /** Draws one step onto the screen. */
    @FunctionalInterface
    interface Frames {
        void render(Inventory inventory, int step);
    }
}
