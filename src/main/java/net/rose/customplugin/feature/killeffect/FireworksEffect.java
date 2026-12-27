package net.rose.customplugin.feature.killeffect;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Coloured bursts above the spot, made of particles so they never hurt anyone. */
public final class FireworksEffect extends AnimatedEffect {

    private static final Color[] COLORS = {
            Color.fromRGB(0xFF3B3B), Color.fromRGB(0xFFD23F), Color.fromRGB(0x3BCEFF), Color.fromRGB(0xC45CFF)
    };
    private static final int GAP_TICKS = 8;
    private static final int POINTS = 70;

    public FireworksEffect(JavaPlugin plugin) {
        super(plugin);
    }

    @Override
    public String id() {
        return "fireworks";
    }

    @Override
    public String displayName() {
        return "Fireworks";
    }

    @Override
    public void play(Location at, Player killer, LivingEntity victim) {
        World world = at.getWorld();
        Location base = at.clone();
        world.playSound(base, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.0f, 1.0f);
        if (full()) return;

        animate(base, GAP_TICKS * (COLORS.length + 1), List.of(), ticks -> {
            if (ticks == 0 || ticks % GAP_TICKS != 0) return;
            burst(world, base, COLORS[ticks / GAP_TICKS - 1]);
        });
    }

    private static void burst(World world, Location base, Color color) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Location center = base.clone().add(random.nextDouble(-1.5, 1.5), random.nextDouble(3, 5),
                random.nextDouble(-1.5, 1.5));
        Particle.DustOptions dust = new Particle.DustOptions(color, 1.4f);
        for (int i = 0; i < POINTS; i++) {
            double y = 1 - 2.0 * (i + 0.5) / POINTS;
            double ring = Math.sqrt(1 - y * y);
            double angle = i * 2.39996;
            Vector offset = new Vector(Math.cos(angle) * ring, y, Math.sin(angle) * ring).multiply(1.3);
            world.spawnParticle(Particle.DUST, center.clone().add(offset), 1, 0, 0, 0, 0, dust);
        }
        world.playSound(center, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1.0f, 1.0f);
    }
}
