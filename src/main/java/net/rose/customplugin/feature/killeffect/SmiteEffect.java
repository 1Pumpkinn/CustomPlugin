package net.rose.customplugin.feature.killeffect;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.List;

/** Three harmless lightning strikes on the spot, leaving smoke and sparks behind. */
public final class SmiteEffect extends AnimatedEffect {

    public SmiteEffect(JavaPlugin plugin) {
        super(plugin);
    }

    @Override
    public String id() {
        return "smite";
    }

    @Override
    public String displayName() {
        return "Lightning";
    }

    @Override
    public void play(Location at, Player killer, LivingEntity victim) {
        World world = at.getWorld();
        Location base = at.clone();
        world.strikeLightningEffect(base);
        if (full()) return;

        animate(base, 30, List.of(), ticks -> {
            if (ticks == 6 || ticks == 12) world.strikeLightningEffect(base);
            world.spawnParticle(Particle.ELECTRIC_SPARK, base.clone().add(0, 1, 0), 6, 0.5, 0.8, 0.5, 0.1);
            if (ticks % 3 == 0) {
                world.spawnParticle(Particle.LARGE_SMOKE, base.clone().add(0, 0.2, 0), 4, 0.4, 0.1, 0.4, 0.01);
            }
        });
    }
}
