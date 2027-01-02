package net.rose.customplugin.api.ability;

import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/**
 * Timed ability effects (a swirl, a beam, a damage zone). Each one ticks every tick until its time is up or it should
 * stop, then cleans up exactly once. Keep one of these per ability and call {@link #stopAll} on shutdown.
 *
 * <pre>
 * tasks.run(40,                          // lasts 2 seconds
 *         () -> !caster.isDead(),        // stops early when this is false
 *         tick -> draw(centre, tick),    // tick is 0, 1, 2 ... 39
 *         () -> display.remove());       // always runs, also on shutdown
 * </pre>
 */
public final class AbilityTasks {

    private final Plugin plugin;
    private final Set<Task> running = new HashSet<>();

    public AbilityTasks(Plugin plugin) {
        this.plugin = plugin;
    }

    public void run(int durationTicks, BooleanSupplier keepGoing, IntConsumer tick, Runnable cleanup) {
        Task task = new Task(durationTicks, keepGoing, tick, cleanup);
        running.add(task);
        task.runTaskTimer(plugin, 0L, 1L);
    }

    /** Stops everything still running, including each cleanup. */
    public void stopAll() {
        Set.copyOf(running).forEach(Task::stop);
    }

    private final class Task extends BukkitRunnable {

        private final int durationTicks;
        private final BooleanSupplier keepGoing;
        private final IntConsumer tick;
        private final Runnable cleanup;
        private int ticks;

        private Task(int durationTicks, BooleanSupplier keepGoing, IntConsumer tick, Runnable cleanup) {
            this.durationTicks = durationTicks;
            this.keepGoing = keepGoing;
            this.tick = tick;
            this.cleanup = cleanup;
        }

        @Override
        public void run() {
            if (ticks >= durationTicks || !keepGoing.getAsBoolean()) {
                stop();
                return;
            }
            tick.accept(ticks++);
        }

        private void stop() {
            if (!running.remove(this)) return;
            cancel();
            cleanup.run();
        }
    }
}
