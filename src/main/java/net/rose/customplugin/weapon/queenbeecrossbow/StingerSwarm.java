package net.rose.customplugin.weapon.queenbeecrossbow;

import net.rose.customplugin.api.damage.DeathMessages;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.target.Targets;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Five homing stingers, a quarter of a heart of true damage each. They target whoever is closest to the crosshair. */
public final class StingerSwarm {

    private static final int COUNT = 5;
    private static final double DAMAGE = 0.5;                // a quarter of a heart
    /** Blocks per tick per stinger, varied so they don't move together. */
    private static final double[] SPEEDS = {1.05, 1.45, 1.25, 1.6, 0.9};
    private static final int MAX_TICKS = 50;
    private static final int FAN_DELAY_TICKS = 1;            // delay so the fan shows
    /** Homing strength, same order as {@link #SPEEDS}. */
    private static final double[] TURNS = {0.12, 0.2, 0.15, 0.23, 0.09};
    private static final double TARGET_RANGE = 30.0;
    private static final double TARGET_CONE_DEGREES = 50.0;
    private static final double REACQUIRE_RANGE = 6.0;
    private static final double HIT_RAY_SIZE = 0.4;
    private static final float SPREAD_DEGREES = 3.0f;        // between stingers
    private static final float MODEL_SCALE = 2.5f;           // the model is only ~3px
    /** The model's tip points along +Y. */
    private static final Vector3f MODEL_AXIS = new Vector3f(0f, 1f, 0f);

    private final JavaPlugin plugin;
    private final DeathMessages deaths;
    private final String deathKey;
    private final ItemStack stingerItem;
    private final Set<Flight> flights = new HashSet<>();

    public StingerSwarm(JavaPlugin plugin, DeathMessages deaths, String deathKey) {
        this.plugin = plugin;
        this.deaths = deaths;
        this.deathKey = deathKey;
        ItemStack stack = new ItemStack(Material.STICK); // base item is never seen
        stack.editMeta(meta -> meta.setItemModel(new NamespacedKey(plugin, "stinger")));
        this.stingerItem = stack;
    }

    public void launch(Player owner) {
        Location eye = owner.getEyeLocation();
        List<LivingEntity> targets = targetsInFront(owner, eye);
        World world = owner.getWorld();

        for (int i = 0; i < COUNT; i++) {
            Location aim = eye.clone();
            aim.setYaw(eye.getYaw() + (i - COUNT / 2) * SPREAD_DEGREES);
            aim.setPitch(eye.getPitch());
            Vector direction = aim.getDirection();
            Location start = eye.clone().add(eye.getDirection().multiply(0.8)).subtract(0, 0.2, 0);
            LivingEntity target = targets.isEmpty() ? null : targets.getFirst();
            new Flight(owner, start, direction, target, SPEEDS[i], TURNS[i]).begin();
        }
        world.playSound(eye, Sound.ITEM_CROSSBOW_SHOOT, SoundCategory.PLAYERS, 1.0f, 1.3f);
        world.playSound(eye, Sound.ENTITY_BEE_STING, SoundCategory.PLAYERS, 0.8f, 1.6f);
    }

    public void removeAll() {
        for (Flight flight : new ArrayList<>(flights)) flight.end();
        flights.clear();
    }

    /** Valid visible target closest to the crosshair (empty if none). */
    private List<LivingEntity> targetsInFront(Player owner, Location eye) {
        Vector look = eye.getDirection();
        double minDot = Math.cos(Math.toRadians(TARGET_CONE_DEGREES));
        return owner.getWorld().getNearbyLivingEntities(eye, TARGET_RANGE).stream()
                .filter(e -> Targets.canTarget(owner, e))
                .filter(e -> {
                    Vector to = centre(e).subtract(eye.toVector());
                    return to.lengthSquared() > 0.01 && to.normalize().dot(look) >= minDot;
                })
                .filter(owner::hasLineOfSight)
                .sorted(Comparator.comparingDouble(e -> -centre(e).subtract(eye.toVector()).normalize().dot(look)))
                .limit(1)
                .toList();
    }

    private static Vector centre(LivingEntity entity) {
        return entity.getLocation().add(0, entity.getHeight() * 0.55, 0).toVector();
    }

    private final class Flight extends BukkitRunnable {
        private final Player owner;
        private final Vector position;
        private final Vector direction;
        private final double speed;
        private final double turn;
        private LivingEntity target;
        private ItemDisplay display;
        private int ticks = 0;
        private boolean ended = false;

        private Flight(Player owner, Location start, Vector direction, LivingEntity target,
                       double speed, double turn) {
            this.owner = owner;
            this.speed = speed;
            this.turn = turn;
            this.position = start.toVector();
            this.direction = direction.normalize();
            this.target = target;
            Location spawn = start.clone();
            spawn.setYaw(0f); // only the transformation rotates it
            spawn.setPitch(0f);
            this.display = start.getWorld().spawn(spawn, ItemDisplay.class, d -> {
                d.setItemStack(stingerItem.clone());
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setPersistent(false);
                d.setTeleportDuration(1);
                d.setInterpolationDuration(1);
                d.setTransformation(pose(this.direction));
            });
        }

        private void begin() {
            flights.add(this);
            runTaskTimer(plugin, 1L, 1L);
        }

        @Override
        public void run() {
            if (!owner.isOnline() || !display.isValid() || ticks++ >= MAX_TICKS) {
                end();
                return;
            }
            World world = display.getWorld();

            if (ticks > FAN_DELAY_TICKS) {
                if (target == null || Targets.isGone(target)) target = nearestTarget(world);
                if (target != null) {
                    Vector desired = centre(target).subtract(position);
                    if (desired.lengthSquared() > 0.0001) {
                        direction.multiply(1.0 - turn).add(desired.normalize().multiply(turn));
                        if (direction.lengthSquared() < 0.0001) direction.copy(desired);
                        direction.normalize();
                    }
                }
            }

            Location here = position.toLocation(world);
            RayTraceResult block = world.rayTraceBlocks(here, direction, speed, FluidCollisionMode.NEVER, true);
            double reach = block == null ? speed : here.toVector().distance(block.getHitPosition());
            RayTraceResult entity = world.rayTraceEntities(here, direction, reach, HIT_RAY_SIZE,
                    e -> e instanceof LivingEntity && Targets.canTarget(owner, e));
            if (entity != null && entity.getHitEntity() instanceof LivingEntity victim) {
                hit(victim, world);
                end();
                return;
            }
            if (block != null) {
                world.spawnParticle(Particle.CRIT, block.getHitPosition().toLocation(world), 3, 0.05, 0.05, 0.05, 0.1);
                end();
                return;
            }

            position.add(direction.clone().multiply(speed));
            Location next = position.toLocation(world);
            next.setYaw(0f);
            next.setPitch(0f);
            display.setTransformation(pose(direction));
            display.teleport(next);
            world.spawnParticle(Particle.CRIT, next, 1, 0.0, 0.0, 0.0, 0.0);
        }

        private LivingEntity nearestTarget(World world) {
            return world.getNearbyLivingEntities(position.toLocation(world), REACQUIRE_RANGE).stream()
                    .filter(e -> Targets.canTarget(owner, e))
                    .min(Comparator.comparingDouble(e -> centre(e).distanceSquared(position)))
                    .orElse(null);
        }

        private void hit(LivingEntity victim, World world) {
            deaths.mark(victim, owner, deathKey);
            TrueDamage.apply(victim, DAMAGE, owner);
            world.playSound(victim.getLocation(), Sound.ENTITY_BEE_STING, SoundCategory.PLAYERS, 0.7f, 1.4f);
            world.spawnParticle(Particle.DAMAGE_INDICATOR, victim.getLocation().add(0, victim.getHeight() * 0.55, 0),
                    1, 0.1, 0.1, 0.1, 0.0);
        }

        private void end() {
            if (ended) return;
            ended = true;
            flights.remove(this);
            if (!isCancelled()) cancel();
            if (display != null && display.isValid()) display.remove();
        }
    }

    /** Points the tip along {@code direction} and scales it. */
    private static Transformation pose(Vector direction) {
        Quaternionf rotation = new Quaternionf().rotationTo(MODEL_AXIS,
                new Vector3f((float) direction.getX(), (float) direction.getY(), (float) direction.getZ()).normalize());
        return new Transformation(new Vector3f(), rotation, new Vector3f(MODEL_SCALE), new Quaternionf());
    }
}
