package net.rose.customPlugin.weapon.christmastreemace;

import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/**
 * The damage gift: a massive star flies straight ahead and explodes on the first player, mob or block it touches (or
 * at the end of its flight). Everything in {@link #RADIUS} takes true damage, most in the middle and less towards the
 * edge, and is pushed away from the blast.
 */
public final class StarBlast {

    public static final double RADIUS = 5.0;
    public static final double CENTER_DAMAGE = 8.0; // 4 hearts
    public static final double EDGE_DAMAGE = 4.0;   // 2 hearts

    private static final double SPEED = 1.1;        // blocks per tick
    private static final int MAX_TICKS = 45;
    private static final double START_OFFSET = 1.5; // in front of the eyes
    private static final double HIT_RADIUS = 1.6;   // the star is big: it hits what it passes close to
    private static final float STAR_SCALE = 3.5f;
    private static final float SPIN_PER_TICK = 0.35f;
    private static final double PUSH = 0.7;

    private final JavaPlugin plugin;
    private final DeathMessages deaths;
    private final String deathKey;
    private final Set<Star> stars = new HashSet<>();

    private static final class Star {
        private BukkitRunnable task;
        private ItemDisplay display;

        private void stop() {
            if (task != null) task.cancel();
            if (display != null && display.isValid()) display.remove();
        }
    }

    public StarBlast(JavaPlugin plugin, DeathMessages deaths, String deathKey) {
        this.plugin = plugin;
        this.deaths = deaths;
        this.deathKey = deathKey;
    }

    public void fire(Player owner) {
        World world = owner.getWorld();
        Vector direction = owner.getEyeLocation().getDirection().normalize();
        Location start = owner.getEyeLocation().add(direction.clone().multiply(START_OFFSET));

        Star star = new Star();
        star.display = world.spawn(start, ItemDisplay.class, display -> {
            display.setItemStack(starItem());
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            display.setBillboard(Display.Billboard.CENTER);
            display.setBrightness(new Display.Brightness(15, 15));
            display.setPersistent(false);
            display.setTeleportDuration(1);
            display.setInterpolationDuration(1);
            display.setTransformation(transformation(0f));
        });
        stars.add(star);

        world.playSound(start, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.2f, 0.7f);
        world.playSound(start, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1.2f, 1.2f);

        star.task = new BukkitRunnable() {
            private final Location position = start.clone();
            private int ticks = 0;
            private float angle = 0f;

            @Override
            public void run() {
                if (!owner.isOnline() || !star.display.isValid() || !owner.getWorld().equals(world)) {
                    finish();
                    return;
                }

                RayTraceResult wall = world.rayTraceBlocks(position, direction, SPEED, FluidCollisionMode.NEVER, true);
                Location next = wall != null
                        ? wall.getHitPosition().toLocation(world).subtract(direction.clone().multiply(0.3))
                        : position.clone().add(direction.clone().multiply(SPEED));

                LivingEntity hit = firstTarget(owner, next);
                if (hit != null) {
                    explode(owner, hit.getLocation().add(0, hit.getHeight() * 0.5, 0));
                    finish();
                    return;
                }
                if (wall != null || ++ticks >= MAX_TICKS) {
                    explode(owner, next);
                    finish();
                    return;
                }

                position.setX(next.getX());
                position.setY(next.getY());
                position.setZ(next.getZ());
                star.display.teleport(position);
                angle += SPIN_PER_TICK;
                star.display.setInterpolationDelay(0);
                star.display.setTransformation(transformation(angle));

                world.spawnParticle(Particle.END_ROD, position, 4, 0.5, 0.5, 0.5, 0.02);
                world.spawnParticle(Particle.FIREWORK, position, 3, 0.4, 0.4, 0.4, 0.03);
            }

            private void finish() {
                stars.remove(star);
                star.stop();
            }
        };
        star.task.runTaskTimer(plugin, 1L, 1L);
    }

    /** The North Star model from the resource pack (customplugin:item/north_star); the base item is never seen. */
    private ItemStack starItem() {
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(new NamespacedKey(plugin, "north_star"));
        stack.setItemMeta(meta);
        return stack;
    }

    public void shutdown() {
        for (Star star : new ArrayList<>(stars)) star.stop();
        stars.clear();
    }

    private static Transformation transformation(float angle) {
        return new Transformation(new Vector3f(), new Quaternionf().rotateZ(angle),
                new Vector3f(STAR_SCALE), new Quaternionf());
    }

    private static LivingEntity firstTarget(Player owner, Location at) {
        for (Entity entity : at.getWorld().getNearbyEntities(at, HIT_RADIUS, HIT_RADIUS, HIT_RADIUS)) {
            if (Targets.canTarget(owner, entity)) return (LivingEntity) entity;
        }
        return null;
    }

    private void explode(Player owner, Location at) {
        World world = at.getWorld();
        world.playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 1.4f, 1.2f);
        world.playSound(at, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 1.5f, 0.8f);
        world.playSound(at, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 1.5f, 1.0f);
        world.spawnParticle(Particle.EXPLOSION, at, 3, 1.0, 1.0, 1.0, 0.0);
        world.spawnParticle(Particle.FIREWORK, at, 120, 2.0, 2.0, 2.0, 0.15);
        world.spawnParticle(Particle.END_ROD, at, 60, 2.5, 2.5, 2.5, 0.1);
        world.spawnParticle(Particle.SNOWFLAKE, at, 60, 2.5, 2.5, 2.5, 0.05);

        for (LivingEntity target : world.getNearbyLivingEntities(at, RADIUS)) {
            if (!Targets.canTarget(owner, target)) continue;

            Vector centre = target.getLocation().add(0, target.getHeight() * 0.5, 0).toVector();
            double distance = centre.distance(at.toVector());
            if (distance > RADIUS) continue;

            double damage = CENTER_DAMAGE - (CENTER_DAMAGE - EDGE_DAMAGE) * (distance / RADIUS);
            deaths.mark(target, owner, deathKey);
            TrueDamage.apply(target, damage, owner);
            if (Targets.isGone(target)) continue;

            Vector push = centre.clone().subtract(at.toVector());
            if (push.lengthSquared() < 1.0E-4) push = new Vector(0, 1, 0);
            push.normalize().multiply(PUSH);
            push.setY(Math.max(push.getY(), 0.35));
            target.setVelocity(target.getVelocity().add(push));
        }
    }
}
