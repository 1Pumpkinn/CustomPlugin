package net.rose.customPlugin.killeffect;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Christmas: a snowman pops up where the player died, facing the killer, with snowflakes and red and green sparkles
 * around it and a few soft bells. It shrinks away after a couple of seconds.
 */
public final class SnowmanEffect implements KillEffect {

    private static final int STAY_TICKS = 50;
    private static final int POP_TICKS = 8;
    /** Snowmen standing at the same time; past this a kill only gets the particles, so a brawl can't flood the world. */
    private static final int MAX_AT_ONCE = 12;

    /** One block of the snowman: its middle (relative to the feet, facing +Z) and its size. */
    private record Piece(Material material, float x, float y, float z, float width, float height, float depth) {
    }

    /** The body: three balls of snow, a carrot nose and two coal eyes. */
    private static final List<Piece> PIECES = List.of(
            new Piece(Material.SNOW_BLOCK, 0f, 0.45f, 0f, 0.90f, 0.90f, 0.90f),
            new Piece(Material.SNOW_BLOCK, 0f, 1.20f, 0f, 0.65f, 0.65f, 0.65f),
            new Piece(Material.SNOW_BLOCK, 0f, 1.65f, 0f, 0.45f, 0.45f, 0.45f),
            new Piece(Material.ORANGE_CONCRETE, 0f, 1.62f, 0.36f, 0.10f, 0.10f, 0.28f),
            new Piece(Material.COAL_BLOCK, -0.10f, 1.74f, 0.22f, 0.07f, 0.07f, 0.05f),
            new Piece(Material.COAL_BLOCK, 0.10f, 1.74f, 0.22f, 0.07f, 0.07f, 0.05f));

    private record Spawned(BlockDisplay display, Piece piece) {
    }

    private record Running(List<Spawned> parts, BukkitTask task) {
    }

    private final JavaPlugin plugin;
    private final Set<Running> running = new HashSet<>();

    public SnowmanEffect(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String id() {
        return "snowman";
    }

    @Override
    public String displayName() {
        return "Snowman";
    }

    @Override
    public void play(Location at, Player killer, Player victim) {
        World world = at.getWorld();
        Location base = at.clone();
        base.setPitch(0f);
        // The snowman turns to face the killer, so its nose points at them.
        base.setYaw(killer.getWorld().equals(world) ? yawTowards(base, killer.getLocation()) : 0f);

        world.spawnParticle(Particle.SNOWFLAKE, base.clone().add(0, 1, 0), 40, 0.5, 0.8, 0.5, 0.05);
        world.spawnParticle(Particle.ITEM_SNOWBALL, base.clone().add(0, 1, 0), 20, 0.4, 0.6, 0.4, 0.05);
        world.playSound(base, Sound.BLOCK_SNOW_BREAK, 0.7f, 1.0f);
        bells(world, base);

        if (running.size() >= MAX_AT_ONCE) return;

        List<Spawned> parts = new ArrayList<>();
        for (Piece piece : PIECES) {
            BlockDisplay display = world.spawn(base, BlockDisplay.class, d -> {
                d.setBlock(piece.material().createBlockData());
                d.setPersistent(false);
                d.setInvulnerable(true);
                d.setGravity(false);
                d.setShadowRadius(0f);
                d.setTransformation(transform(piece, 0f)); // starts at nothing and grows in
            });
            parts.add(new Spawned(display, piece));
        }

        Running[] self = new Running[1];
        BukkitTask task = new BukkitRunnable() {
            private int ticks = 0;

            @Override
            public void run() {
                if (!parts.get(0).display().isValid()) {
                    finish();
                    return;
                }
                if (ticks == 1) scale(parts, 1f);
                if (ticks % 5 == 0) sparkle(world, base, ticks);
                if (ticks == STAY_TICKS) {
                    scale(parts, 0f);
                    world.spawnParticle(Particle.SNOWFLAKE, base.clone().add(0, 1, 0), 30, 0.4, 0.7, 0.4, 0.04);
                }
                if (ticks >= STAY_TICKS + POP_TICKS) {
                    finish();
                    return;
                }
                ticks++;
            }

            private void finish() {
                cancel();
                remove(parts);
                running.remove(self[0]);
            }
        }.runTaskTimer(plugin, 0L, 1L);

        self[0] = new Running(parts, task);
        running.add(self[0]);
    }

    @Override
    public void shutdown() {
        for (Running r : running) {
            r.task().cancel();
            remove(r.parts());
        }
        running.clear();
    }

    // ------------------------------------------------------------------ Parts

    private static void remove(List<Spawned> parts) {
        for (Spawned part : parts) {
            if (part.display().isValid()) part.display().remove();
        }
    }

    /** Slides every part to {@code factor} of its size (1 = full, 0 = nothing); the client interpolates. */
    private static void scale(List<Spawned> parts, float factor) {
        for (Spawned part : parts) {
            BlockDisplay display = part.display();
            if (!display.isValid()) continue;
            display.setInterpolationDelay(0);
            display.setInterpolationDuration(POP_TICKS);
            display.setTransformation(transform(part.piece(), factor));
        }
    }

    /**
     * A block display's origin is its corner, so each piece is moved back by half its (scaled) size to sit centered
     * on its middle. Shrinking toward the middle keeps the stack together while it grows in and out.
     */
    private static Transformation transform(Piece piece, float factor) {
        Vector3f size = new Vector3f(piece.width(), piece.height(), piece.depth()).mul(factor);
        Vector3f translation = new Vector3f(piece.x(), piece.y(), piece.z()).sub(new Vector3f(size).mul(0.5f));
        return new Transformation(translation, new AxisAngle4f(), size, new AxisAngle4f());
    }

    // ------------------------------------------------------------------ Particles and sound

    private static void sparkle(World world, Location base, int ticks) {
        Particle.DustOptions red = new Particle.DustOptions(Color.fromRGB(0xD42426), 1.2f);
        Particle.DustOptions green = new Particle.DustOptions(Color.fromRGB(0x1B8A3A), 1.2f);
        double angle = ticks * 0.5;
        double y = 0.3 + (ticks % 30) / 30.0 * 1.6;
        for (int i = 0; i < 2; i++) {
            double a = angle + Math.PI * i;
            world.spawnParticle(Particle.DUST, base.clone().add(Math.cos(a) * 0.9, y, Math.sin(a) * 0.9),
                    1, 0, 0, 0, 0, i == 0 ? red : green);
        }
        world.spawnParticle(Particle.SNOWFLAKE, base.clone().add(0, 1.8, 0), 3, 0.5, 0.3, 0.5, 0.01);
    }

    /** Three quiet bells, so it jingles without being loud. */
    private void bells(World world, Location at) {
        float[] pitches = {1.2f, 1.5f, 1.8f};
        for (int i = 0; i < pitches.length; i++) {
            final float pitch = pitches[i];
            plugin.getServer().getScheduler().runTaskLater(plugin,
                    () -> world.playSound(at, Sound.BLOCK_NOTE_BLOCK_BELL, 0.35f, pitch), i * 4L);
        }
    }

    /** Minecraft yaw 0 faces +Z; this is the yaw that faces {@code to} from {@code from}. */
    private static float yawTowards(Location from, Location to) {
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        if (dx * dx + dz * dz < 1.0E-4) return 0f;
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }
}
