package net.rose.customplugin.feature.killeffect;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;
import java.util.List;

/** A small gravestone with the victim's name rises out of the ground facing the killer, then sinks again. */
public final class GravestoneEffect extends AnimatedEffect {

    private static final int MOVE_TICKS = 10;
    private static final int STAY_TICKS = 70;
    private static final float HEIGHT = 1.1f;

    public GravestoneEffect(JavaPlugin plugin) {
        super(plugin);
    }

    @Override
    public String id() {
        return "gravestone";
    }

    @Override
    public String displayName() {
        return "Rest In Peace";
    }

    @Override
    public void play(Location at, Player killer, LivingEntity victim) {
        World world = at.getWorld();
        Location base = at.clone();
        base.setPitch(0f);
        double dx = killer.getLocation().getX() - base.getX();
        double dz = killer.getLocation().getZ() - base.getZ();
        base.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));

        world.playSound(base, Sound.BLOCK_STONE_PLACE, 1.0f, 0.6f);
        world.playSound(base, Sound.BLOCK_BELL_USE, 0.6f, 0.6f);
        if (full()) return;

        BlockDisplay stone = world.spawn(base, BlockDisplay.class, d -> {
            prepare(d);
            d.setBlock(Material.STONE.createBlockData());
            d.setTransformation(stone(-HEIGHT));
        });
        TextDisplay name = world.spawn(base.clone().add(0, HEIGHT + 0.25, 0), TextDisplay.class, d -> {
            prepare(d);
            d.text(Component.text("R.I.P - ", NamedTextColor.GRAY)
                    .append(Component.text(victim.getName(), NamedTextColor.WHITE)));
            d.setBillboard(Display.Billboard.CENTER);
        });

        animate(base, STAY_TICKS + MOVE_TICKS, List.of(stone, name), ticks -> {
            if (ticks == 1 || ticks == STAY_TICKS) {
                stone.setInterpolationDelay(0);
                stone.setInterpolationDuration(MOVE_TICKS);
                stone.setTransformation(stone(ticks == 1 ? 0f : -HEIGHT));
            }
            if (ticks < MOVE_TICKS || ticks >= STAY_TICKS) {
                world.spawnParticle(Particle.BLOCK, base.clone().add(0, 0.1, 0), 6, 0.4, 0.05, 0.2,
                        Material.COARSE_DIRT.createBlockData());
            }
        });
    }

    private static Transformation stone(float y) {
        return new Transformation(new Vector3f(-0.4f, y, -0.1f), new AxisAngle4f(),
                new Vector3f(0.8f, HEIGHT, 0.2f), new AxisAngle4f());
    }
}
