package net.rose.customplugin.feature.crate.animation;

import net.rose.customplugin.feature.crate.Crate;
import net.rose.customplugin.feature.crate.CrateReward;

/** An opening shown with display entities above the crate block, seen only by the player who is opening it. */
public non-sealed interface DisplayAnimation extends CrateAnimation {

    /**
     * Spawns the entities on the stage and returns what moves them. As with screens, the scene gets steps
     * {@code 0..steps} and the winner has to be what stands out on step {@code steps}.
     */
    Scene plan(DisplayStage stage, Crate crate, CrateReward winner, int steps);

    /** Draws one step. {@code ticks} is how long until the next one, for smooth movement. */
    @FunctionalInterface
    interface Scene {
        void render(int step, int ticks);
    }
}
