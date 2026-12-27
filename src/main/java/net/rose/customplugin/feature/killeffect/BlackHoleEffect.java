package net.rose.customplugin.feature.killeffect;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.List;

/** A dark core pulls rings of particles inward, then collapses with a bang. Visual only. */
public final class BlackHoleEffect extends AnimatedEffect {

    private static final int PULL_TICKS = 30;

    public BlackHoleEffect(JavaPlugin plugin) {
        super(plugin);
    }

    @Override
    public String id() {
        return "blackhole";
    }

    @Override
    public String displayName() {
        return "Black Hole";
    }

    @Override
    public void play(Location at, Player killer, LivingEntity victim) {
        World world = at.getWorld();
        Location center = at.clone().add(0, 1.2, 0);
        world.playSound(center, Sound.BLOCK_PORTAL_TRIGGER, 0.4f, 1.8f);
        if (full()) return;

        animate(center, PULL_TICKS + 1, List.of(), ticks -> {
            if (ticks == PULL_TICKS) {
                world.spawnParticle(Particle.EXPLOSION, center, 1);
                world.spawnParticle(Particle.END_ROD, center, 40, 0, 0, 0, 0.25);
                world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.4f);
                return;
            }
            double radius = 2.5 * (1.0 - (double) ticks / PULL_TICKS);
            for (int arm = 0; arm < 4; arm++) {
                double angle = ticks * 0.35 + arm * Math.PI / 2;
                Location point = center.clone().add(Math.cos(angle) * radius, Math.sin(angle * 2) * radius * 0.3,
                        Math.sin(angle) * radius);
                world.spawnParticle(Particle.REVERSE_PORTAL, point, 3, 0.05, 0.05, 0.05, 0);
            }
            world.spawnParticle(Particle.SQUID_INK, center, 6, 0.1, 0.1, 0.1, 0);
        });
    }
}
