package net.rose.customPlugin.weapon.gingerbreadshield;

import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Shulker;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Gingerbread Shield's wall. It is drawn with block displays and made solid with invisible, inert shulkers (a
 * shulker's hitbox stops players the way a boat does), so no block in the world is ever changed. Every entity is non
 * persistent and is removed when the wall expires or the plugin disables.
 */
final class GingerbreadWalls {

    static final int WIDTH = 5;
    static final int HEIGHT = 3;
    static final int STAND_TICKS = 6 * 20;

    private static final double DISTANCE = 2.5;
    private static final float DEPTH = 0.5f;
    private static final float TRIM = 0.18f;
    private static final float TRIM_DEPTH = 0.62f;
    private static final float GUMDROP = 0.3f;

    private static final BlockData BODY = Material.ORANGE_TERRACOTTA.createBlockData();
    private static final BlockData ICING = Material.WHITE_CONCRETE.createBlockData();
    private static final BlockData RED_DROP = Material.RED_CONCRETE.createBlockData();
    private static final BlockData GREEN_DROP = Material.LIME_CONCRETE.createBlockData();

    private final JavaPlugin plugin;
    private final Set<Wall> walls = new HashSet<>();

    GingerbreadWalls(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    void place(Player owner) {
        World world = owner.getWorld();
        Vector facing = owner.getLocation().getDirection().setY(0);
        if (facing.lengthSquared() < 1.0E-4) facing = new Vector(0, 0, 1);
        facing.normalize();
        Vector right = new Vector(-facing.getZ(), 0, facing.getX());
        float yaw = (float) Math.toDegrees(Math.atan2(-facing.getX(), facing.getZ()));

        Location center = owner.getLocation().add(facing.clone().multiply(DISTANCE));
        double referenceY = owner.getLocation().getY();
        Wall wall = new Wall();

        int half = WIDTH / 2;
        for (int i = -half; i <= half; i++) {
            Location column = center.clone().add(right.clone().multiply(i));
            column.setY(Ground.y(column, referenceY));
            column.setYaw(yaw);
            column.setPitch(0f);

            for (int h = 0; h < HEIGHT; h++) {
                Location cell = column.clone().add(0, h, 0);
                wall.parts.add(solid(cell));
                wall.parts.add(box(cell, BODY, 1f, 1f, DEPTH, 0f));
            }
            wall.parts.add(box(column.clone().add(0, HEIGHT - TRIM, 0), ICING, 1f, TRIM, TRIM_DEPTH, 0f));
            wall.parts.add(box(column, ICING, 1f, TRIM, TRIM_DEPTH, 0f));
            wall.parts.add(box(column.clone().add(0, HEIGHT / 2.0 - GUMDROP / 2, 0),
                    (i + half) % 2 == 0 ? RED_DROP : GREEN_DROP, GUMDROP, GUMDROP, DEPTH + 0.2f, 0f));

            world.spawnParticle(Particle.BLOCK, column.clone().add(0, HEIGHT / 2.0, 0), 8, 0.4, 1.0, 0.3, 0.05, BODY);
        }

        world.playSound(center, Sound.BLOCK_BONE_BLOCK_PLACE, 1f, 0.8f);
        world.playSound(center, Sound.BLOCK_BONE_BLOCK_PLACE, 1f, 1.2f);

        walls.add(wall);
        wall.expiry = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            world.playSound(center, Sound.BLOCK_BONE_BLOCK_BREAK, 1f, 0.8f);
            for (int i = -half; i <= half; i++) {
                world.spawnParticle(Particle.BLOCK, center.clone().add(right.clone().multiply(i)).add(0, HEIGHT / 2.0, 0),
                        12, 0.4, 1.0, 0.3, 0.05, BODY);
            }
            wall.remove();
        }, STAND_TICKS);
    }

    void removeAll() {
        for (Wall wall : new ArrayList<>(walls)) wall.remove();
    }

    private Shulker solid(Location at) {
        return at.getWorld().spawn(at, Shulker.class, shulker -> {
            shulker.setAI(false);
            shulker.setInvisible(true);
            shulker.setInvulnerable(true);
            shulker.setSilent(true);
            shulker.setGravity(false);
            shulker.setPersistent(false);
            shulker.setPeek(0f);
            shulker.addScoreboardTag(Targets.HELPER_TAG); // aim and area hits pass through it
        });
    }

    /** A box centered on the entity's X and Z, {@code lift} above its feet, sized in blocks. */
    private BlockDisplay box(Location at, BlockData block, float width, float height, float depth, float lift) {
        return at.getWorld().spawn(at, BlockDisplay.class, display -> {
            display.setBlock(block);
            display.setTransformation(new Transformation(
                    new Vector3f(-width / 2f, lift, -depth / 2f), new AxisAngle4f(),
                    new Vector3f(width, height, depth), new AxisAngle4f()));
            display.setPersistent(false);
        });
    }

    private final class Wall {
        private final List<Entity> parts = new ArrayList<>();
        private BukkitTask expiry;

        private void remove() {
            if (expiry != null) expiry.cancel();
            for (Entity part : parts) {
                if (part.isValid()) part.remove();
            }
            parts.clear();
            walls.remove(this);
        }
    }
}
