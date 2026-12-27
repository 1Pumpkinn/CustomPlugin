package net.rose.customplugin.feature.killeffect;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** A ring of swords appears above the spot, then they drop one by one and stick into the ground. */
public final class SwordsEffect extends AnimatedEffect {

    private static final int SWORDS = 8;
    private static final int WAIT_TICKS = 6;
    private static final int GAP_TICKS = 2;
    private static final int FALL_TICKS = 5;
    private static final int DURATION_TICKS = 70;
    private static final double RADIUS = 1.3;
    private static final double START_HEIGHT = 4.5;
    private static final double STUCK_HEIGHT = 0.6;
    private static final float SCALE = 1.2f;

    public SwordsEffect(JavaPlugin plugin) {
        super(plugin);
    }

    @Override
    public String id() {
        return "swords";
    }

    @Override
    public String displayName() {
        return "Falling Swords";
    }

    @Override
    public void play(Location at, Player killer, LivingEntity victim) {
        World world = at.getWorld();
        Location base = at.clone();
        base.setPitch(0f);
        world.playSound(base, Sound.ITEM_TRIDENT_RETURN, 1.0f, 0.7f);
        if (full()) return;

        ItemStack sword = new ItemStack(Material.IRON_SWORD);
        // The sword sprite is diagonal, so it is turned until the tip points down.
        Transformation pointDown = new Transformation(new Vector3f(),
                new AxisAngle4f((float) Math.toRadians(135), 0f, 0f, 1f),
                new Vector3f(SCALE, SCALE, SCALE), new AxisAngle4f());
        List<Entity> swords = new ArrayList<>();
        for (int i = 0; i < SWORDS; i++) {
            double angle = 2 * Math.PI * i / SWORDS;
            Location spot = base.clone().add(Math.cos(angle) * RADIUS, START_HEIGHT, Math.sin(angle) * RADIUS);
            spot.setYaw((float) Math.toDegrees(angle));
            swords.add(world.spawn(spot, ItemDisplay.class, d -> {
                prepare(d);
                d.setItemStack(sword);
                d.setTransformation(pointDown);
                d.setTeleportDuration(FALL_TICKS);
            }));
        }

        animate(base, DURATION_TICKS, swords, ticks -> {
            for (int i = 0; i < SWORDS; i++) {
                int fallAt = WAIT_TICKS + i * GAP_TICKS;
                Entity blade = swords.get(i);
                if (ticks == fallAt) {
                    Location down = blade.getLocation();
                    down.setY(base.getY() + STUCK_HEIGHT);
                    blade.teleport(down);
                } else if (ticks == fallAt + FALL_TICKS) {
                    Location hit = blade.getLocation();
                    hit.setY(base.getY() + 0.1);
                    world.spawnParticle(Particle.CRIT, hit, 8, 0.15, 0.05, 0.15, 0.2);
                    world.playSound(hit, Sound.ITEM_TRIDENT_HIT_GROUND, 0.6f, 1.2f);
                }
            }
        });
    }
}
