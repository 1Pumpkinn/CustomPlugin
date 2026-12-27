package net.rose.customplugin.feature.killeffect;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** A burst of baby chickens and feathers. The chickens can't be hurt and vanish after a few seconds. */
public final class ChickensEffect extends AnimatedEffect {

    private static final int CHICKENS = 8;
    private static final int DURATION_TICKS = 60;

    public ChickensEffect(JavaPlugin plugin) {
        super(plugin);
    }

    @Override
    public String id() {
        return "chickens";
    }

    @Override
    public String displayName() {
        return "Chickens :P";
    }

    @Override
    public void play(Location at, Player killer, LivingEntity victim) {
        World world = at.getWorld();
        Location base = at.clone().add(0, 0.5, 0);
        world.playSound(base, Sound.ENTITY_CHICKEN_EGG, 1.0f, 0.8f);
        world.playSound(base, Sound.ENTITY_CHICKEN_HURT, 1.0f, 1.3f);
        feathers(world, base, 25);
        if (full()) return;

        ThreadLocalRandom random = ThreadLocalRandom.current();
        List<Entity> chickens = new ArrayList<>();
        for (int i = 0; i < CHICKENS; i++) {
            Chicken chicken = world.spawn(base, Chicken.class, c -> {
                c.setBaby();
                c.setPersistent(false);
                c.setInvulnerable(true);
                c.setCollidable(false);
            });
            chicken.setVelocity(new Vector(random.nextDouble(-0.3, 0.3), random.nextDouble(0.3, 0.55),
                    random.nextDouble(-0.3, 0.3)));
            chickens.add(chicken);
        }

        animate(base, DURATION_TICKS, chickens, ticks -> {
            if (ticks % 10 == 5) world.playSound(base, Sound.ENTITY_CHICKEN_AMBIENT, 0.8f, 1.6f);
            if (ticks == DURATION_TICKS - 1) {
                chickens.forEach(chicken -> feathers(world, chicken.getLocation(), 6));
            }
        });
    }

    private static void feathers(World world, Location at, int count) {
        world.spawnParticle(Particle.CLOUD, at, count / 2, 0.2, 0.2, 0.2, 0.05);
        world.spawnParticle(Particle.END_ROD, at, count / 3, 0.2, 0.2, 0.2, 0.06);
    }
}
