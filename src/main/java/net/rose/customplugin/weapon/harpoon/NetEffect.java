package net.rose.customplugin.weapon.harpoon;

import net.rose.customplugin.api.target.Targets;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Thrown net that lasts 5s on the ground, slowing targets and blocking jumps. Display entities only. */
public final class NetEffect {

    private static final double THROW_SPEED = 1.2;          // blocks per tick
    private static final double GRAVITY = 0.05;             // per tick
    private static final int MAX_FLIGHT_TICKS = 100;
    private static final double CATCH_RADIUS = 0.7;         // mid-air catch radius

    private static final double NET_RADIUS = 3.0;
    private static final double NET_HEIGHT = 1.5;           // height that still counts as inside
    private static final int NET_TICKS = 100;               // 5s
    private static final int CHECK_INTERVAL_TICKS = 2;
    private static final int SLOW_TICKS = 8;                // refreshed while inside
    private static final int SLOW_AMPLIFIER = 2;            // Slowness III
    private static final int JUMP_RELEASE_TICKS = 4;        // jump returns this soon after leaving

    private final class Active {
        private final ItemDisplay display;
        private BukkitTask task;

        private Active(ItemDisplay display) {
            this.display = display;
        }

        private void end() {
            active.remove(this);
            if (task != null) task.cancel();
            if (display.isValid()) display.remove();
        }
    }

    private final JavaPlugin plugin;
    private final Set<Active> active = new HashSet<>();

    /** Jump-locked entities and their release tasks. */
    private final Map<LivingEntity, BukkitTask> jumpLocks = new HashMap<>();
    private final NamespacedKey jumpLockKey;

    public NetEffect(JavaPlugin plugin) {
        this.plugin = plugin;
        this.jumpLockKey = new NamespacedKey(plugin, "harpoon_net_jump");
    }

    private void lockJump(LivingEntity entity) {
        AttributeInstance jump = entity.getAttribute(Attribute.JUMP_STRENGTH);
        if (jump == null) return;
        if (jump.getModifier(jumpLockKey) == null) {
            jump.addTransientModifier(new AttributeModifier(jumpLockKey, -1.0,
                    AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
        }
        BukkitTask previous = jumpLocks.put(entity, plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            jumpLocks.remove(entity);
            unlockJump(entity);
        }, JUMP_RELEASE_TICKS));
        if (previous != null) previous.cancel();
    }

    private void unlockJump(LivingEntity entity) {
        AttributeInstance jump = entity.getAttribute(Attribute.JUMP_STRENGTH);
        if (jump != null) jump.removeModifier(jumpLockKey);
    }

    /** Shoots a net where the player is looking. */
    public void launch(Player caster) {
        World world = caster.getWorld();
        Vector direction = caster.getEyeLocation().getDirection().normalize();
        Location start = caster.getEyeLocation().add(direction.clone().multiply(0.8)).subtract(0, 0.2, 0);

        ItemDisplay display = world.spawn(start, ItemDisplay.class, spawned -> {
            spawned.setItemStack(new ItemStack(Material.COBWEB));
            spawned.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            spawned.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                    new Vector3f(0.8f, 0.8f, 0.8f), new Quaternionf()));
            spawned.setBrightness(new Display.Brightness(15, 15));
            spawned.setTeleportDuration(1);
            spawned.setShadowRadius(0f);
            spawned.setPersistent(false);
            spawned.setInvulnerable(true);
        });
        world.playSound(start, Sound.ENTITY_FISHING_BOBBER_THROW, 1f, 0.7f);

        Active flight = new Active(display);
        active.add(flight);
        Vector velocity = direction.multiply(THROW_SPEED);

        flight.task = new BukkitRunnable() {
            private int ticks = 0;

            @Override
            public void run() {
                if (!caster.isOnline() || !display.isValid() || ticks++ >= MAX_FLIGHT_TICKS) {
                    flight.end();
                    return;
                }

                Location at = display.getLocation();
                World flightWorld = at.getWorld();

                for (LivingEntity candidate : at.getNearbyLivingEntities(CATCH_RADIUS, CATCH_RADIUS, CATCH_RADIUS)) {
                    if (!Targets.canTarget(caster, candidate)) continue;
                    flight.end();
                    land(caster, groundBelow(candidate.getLocation()));
                    return;
                }

                velocity.setY(velocity.getY() - GRAVITY);
                double speed = velocity.length();
                RayTraceResult hit = flightWorld.rayTraceBlocks(at, velocity.clone().normalize(), speed,
                        FluidCollisionMode.NEVER, true);
                if (hit == null) {
                    display.teleport(at.add(velocity));
                    return;
                }

                Location point = hit.getHitPosition().toLocation(flightWorld);
                BlockFace face = hit.getHitBlockFace();
                if (face == BlockFace.UP) {
                    flight.end();
                    land(caster, point);
                    return;
                }

                // hit a wall or ceiling: drop down
                if (face != null) point.add(face.getDirection().multiply(0.1));
                velocity.setX(0).setZ(0).setY(Math.min(velocity.getY(), 0));
                display.teleport(point);
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    /** Removes all nets on disable. */
    public void removeAll() {
        for (Active entry : new ArrayList<>(active)) entry.end();
        active.clear();
        jumpLocks.forEach((entity, task) -> {
            task.cancel();
            unlockJump(entity);
        });
        jumpLocks.clear();
    }

    private static Location groundBelow(Location location) {
        RayTraceResult hit = location.getWorld().rayTraceBlocks(location.clone().add(0, 0.5, 0), new Vector(0, -1, 0),
                5.0, FluidCollisionMode.NEVER, true);
        return hit == null ? location : hit.getHitPosition().toLocation(location.getWorld());
    }

    /** Places the net and applies effects while it lasts. */
    private void land(Player caster, Location ground) {
        World world = ground.getWorld();
        Location centre = ground.clone();
        float diameter = (float) (NET_RADIUS * 2);

        ItemDisplay decal = world.spawn(centre.clone().add(0, 0.03, 0), ItemDisplay.class, spawned -> {
            spawned.setItemStack(new ItemStack(Material.COBWEB));
            spawned.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            // rotate the sprite flat
            spawned.setTransformation(new Transformation(new Vector3f(),
                    new Quaternionf().rotationX((float) (-Math.PI / 2)),
                    new Vector3f(diameter, diameter, 1f), new Quaternionf()));
            spawned.setBrightness(new Display.Brightness(15, 15));
            spawned.setShadowRadius(0f);
            spawned.setPersistent(false);
            spawned.setInvulnerable(true);
        });
        world.playSound(centre, Sound.BLOCK_COBWEB_PLACE, 1f, 0.8f);

        Active net = new Active(decal);
        active.add(net);

        net.task = new BukkitRunnable() {
            private int ticks = 0;

            @Override
            public void run() {
                if (!decal.isValid() || ticks >= NET_TICKS) {
                    net.end();
                    return;
                }

                for (LivingEntity entity : centre.getNearbyLivingEntities(NET_RADIUS, NET_HEIGHT, NET_RADIUS)) {
                    if (!Targets.canTarget(caster, entity)) continue;
                    Location feet = entity.getLocation();
                    double dx = feet.getX() - centre.getX();
                    double dz = feet.getZ() - centre.getZ();
                    if (dx * dx + dz * dz > NET_RADIUS * NET_RADIUS) continue;
                    if (feet.getY() < centre.getY() - 0.5 || feet.getY() > centre.getY() + NET_HEIGHT) continue;
                    slow(entity);
                    lockJump(entity);
                }

                if (ticks % 10 == 0) {
                    world.spawnParticle(Particle.WHITE_ASH, centre.clone().add(0, 0.2, 0), 12,
                            NET_RADIUS / 2, 0.1, NET_RADIUS / 2, 0.0);
                }
                ticks += CHECK_INTERVAL_TICKS;
            }
        }.runTaskTimer(plugin, 0L, CHECK_INTERVAL_TICKS);
    }

    private static void slow(LivingEntity entity) {
        PotionEffect current = entity.getPotionEffect(PotionEffectType.SLOWNESS);
        if (current != null && current.getAmplifier() > SLOW_AMPLIFIER) return; // don't weaken a stronger slow
        entity.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, SLOW_TICKS, SLOW_AMPLIFIER, false, true, true));
    }
}
