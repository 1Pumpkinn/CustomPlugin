package net.rose.customplugin.feature.killeffect;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashSet;
import java.util.Set;

/** The victim's soul leaves the body: a burst of soul fire, then a spiral of souls rising into the sky. */
public final class SoulEffect implements KillEffect {

    private static final int DURATION_TICKS = 40;
    private static final double RISE = 3.0;
    private static final double RADIUS = 0.7;
    /** Spirals running at once; past this a kill only gets the burst. */
    private static final int MAX_AT_ONCE = 20;

    private final JavaPlugin plugin;
    private final Set<BukkitTask> running = new HashSet<>();

    public SoulEffect(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String id() {
        return "soul";
    }

    @Override
    public String displayName() {
        return "Soul Harvest";
    }

    @Override
    public void play(Location at, Player killer, LivingEntity victim) {
        World world = at.getWorld();
        Location base = at.clone();

        world.spawnParticle(Particle.SOUL_FIRE_FLAME, base.clone().add(0, 0.8, 0), 25, 0.3, 0.5, 0.3, 0.04);
        world.spawnParticle(Particle.SOUL, base.clone().add(0, 0.5, 0), 12, 0.3, 0.3, 0.3, 0.05);
        world.playSound(base, Sound.PARTICLE_SOUL_ESCAPE, 0.7f, 1.0f);
        world.playSound(base, Sound.BLOCK_SOUL_SAND_BREAK, 0.6f, 0.7f);

        if (running.size() >= MAX_AT_ONCE) return;

        BukkitTask[] self = new BukkitTask[1];
        self[0] = new BukkitRunnable() {
            private int ticks = 0;

            @Override
            public void run() {
                if (ticks >= DURATION_TICKS || !world.isChunkLoaded(base.getBlockX() >> 4, base.getBlockZ() >> 4)) {
                    cancel();
                    running.remove(self[0]);
                    return;
                }
                double progress = (double) ticks / DURATION_TICKS;
                double y = 0.2 + progress * RISE;
                double radius = RADIUS * (1.0 - progress * 0.6); // the spiral tightens as it climbs
                for (int arm = 0; arm < 2; arm++) {
                    double angle = ticks * 0.45 + Math.PI * arm;
                    world.spawnParticle(Particle.SOUL, base.clone().add(Math.cos(angle) * radius, y,
                            Math.sin(angle) * radius), 1, 0, 0, 0, 0);
                }
                if (ticks % 8 == 0) {
                    world.spawnParticle(Particle.SOUL_FIRE_FLAME, base.clone().add(0, y, 0), 2, 0.1, 0.1, 0.1, 0.01);
                }
                ticks++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
        running.add(self[0]);
    }

    @Override
    public void shutdown() {
        for (BukkitTask task : running) task.cancel();
        running.clear();
    }
}
