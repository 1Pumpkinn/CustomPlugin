package net.rose.customplugin.feature.killeffect;

import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntConsumer;

/** A kill effect that runs for a while: it ticks an animation and removes its displays when it ends. */
abstract class AnimatedEffect implements KillEffect {

    /** Animations of one effect running at once, so a brawl can't flood the world. */
    private static final int MAX_AT_ONCE = 12;

    private record Running(BukkitTask task, List<Entity> entities) {
    }

    protected final JavaPlugin plugin;
    private final Set<Running> running = new HashSet<>();

    AnimatedEffect(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    protected final boolean full() {
        return running.size() >= MAX_AT_ONCE;
    }

    /** Calls {@code frame} with 0, 1, ... duration - 1, one per tick, then removes {@code entities}. */
    protected final void animate(Location at, int duration, List<Entity> entities, IntConsumer frame) {
        List<Entity> owned = new ArrayList<>(entities);
        Running[] self = new Running[1];
        BukkitTask task = new BukkitRunnable() {
            private int ticks = 0;

            @Override
            public void run() {
                if (ticks >= duration || !at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) {
                    cancel();
                    owned.forEach(Entity::remove);
                    running.remove(self[0]);
                    return;
                }
                frame.accept(ticks++);
            }
        }.runTaskTimer(plugin, 0L, 1L);
        self[0] = new Running(task, owned);
        running.add(self[0]);
    }

    protected static void prepare(Display display) {
        display.setPersistent(false);
        display.setInvulnerable(true);
        display.setShadowRadius(0f);
    }

    @Override
    public void shutdown() {
        for (Running r : running) {
            r.task().cancel();
            r.entities().forEach(Entity::remove);
        }
        running.clear();
    }
}
