package net.rose.customplugin.weapon.hat;

import net.rose.customplugin.api.damage.DeathMessages;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.feature.spawn.AbilityZone;
import net.rose.customplugin.weapon.disc.SafeDrop;
import net.rose.customplugin.weapon.disc.WeaponReturns;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.BoundingBox;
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
import java.util.UUID;

/**
 * The two hat throws, both using an item display:
 * <ul>
 *   <li>Bounce hat: lands for 2.5s and launches whatever steps on it.</li>
 *   <li>Razor hat: flies straight, sticks to a target's head and cuts them.</li>
 * </ul>
 */
public final class HatEffects {

    private static final double PAD_SPEED = 0.9;
    private static final double PAD_GRAVITY = 0.035;
    private static final int PAD_MAX_FLIGHT_TICKS = 80;
    private static final float PAD_SCALE = 1.4f;
    private static final double PAD_HALF_WIDTH = 0.5;
    private static final double PAD_ZONE_HEIGHT = 0.45;     // height that counts as on the pad
    private static final int BOUNCE_COOLDOWN_TICKS = 10;
    /** Launch speed in blocks per tick (1.6 is a 20+ block jump). */
    private static final double VERTICAL_BOOST = 1.6;
    /** Forward push in blocks per tick (0 = straight up). */
    private static final double HORIZONTAL_BOOST = 1.4;
    /** Past this distance a bounce hat freezes mid-air. */
    private static final double FREEZE_DISTANCE = 6.0;
    /** Pad lifetime in ticks. */
    private static final int PAD_LIFETIME_TICKS = 50;
    /** Caps horizontal speed after a bounce. */
    private static final double MAX_HORIZONTAL_SPEED = 4.0;
    /** Extra catch height for a mid-air pad, for fast falls. */
    private static final double FROZEN_ZONE_BELOW = 1.2;
    /** A mid-air pad ignores things rising faster than this. */
    private static final double FROZEN_MAX_RISE = 0.3;
    /** Fall damage immunity window after a bounce. */
    private static final int BOUNCE_NO_FALL_TICKS = 200;

    private static final double RAZOR_SPEED = 1.3;
    private static final double RAZOR_GRAVITY = 0.01;
    private static final int RAZOR_MAX_FLIGHT_TICKS = 25;
    private static final double RAZOR_RAY_SIZE = 0.4;
    private static final int RAZOR_STICK_TICKS = 60;        // 3s on the victim
    private static final int RAZOR_HIT_INTERVAL = 10;       // cut every 0.5s
    private static final double RAZOR_DAMAGE = 0.75;        // per cut, ignores armor (6 cuts = 2.25 hearts)
    private static final float RAZOR_SCALE = 1.3f;

    /** Hat model centre relative to the display origin. */
    private static final Vector3f HAT_CENTER = new Vector3f(0f, -0.375f, 0f);

    private final JavaPlugin plugin;
    private final Hat hat;
    private final DeathMessages deaths;

    private final Set<Job> jobs = new HashSet<>();
    private final Set<UUID> thrown = new HashSet<>();
    private final Map<UUID, Integer> lastBounce = new HashMap<>();
    /** Tick until which fall damage is cancelled. */
    private final Map<UUID, Integer> noFallUntil = new HashMap<>();

    public HatEffects(JavaPlugin plugin, Hat hat, DeathMessages deaths) {
        this.plugin = plugin;
        this.hat = hat;
        this.deaths = deaths;
    }

    /** Whether the player has a hat out. */
    public boolean hasThrown(Player player) {
        return thrown.contains(player.getUniqueId());
    }

    /** Ends the player's hats and returns them. */
    public void cancel(Player player) {
        for (Job job : new ArrayList<>(jobs)) {
            if (job.owner.getUniqueId().equals(player.getUniqueId())) job.stop(false);
        }
    }

    /** Ends the player's hats and drops them (on death). */
    public void cancelAndDrop(Player player) {
        for (Job job : new ArrayList<>(jobs)) {
            if (job.owner.getUniqueId().equals(player.getUniqueId())) job.stop(true);
        }
    }

    /** Ends all hats on disable. */
    public void removeAll() {
        for (Job job : new ArrayList<>(jobs)) job.stop(false);
        lastBounce.clear();
        noFallUntil.clear();
    }

    /** True once if a recent bounce should cancel this fall damage. */
    public boolean consumeFallImmunity(LivingEntity entity) {
        Integer until = noFallUntil.remove(entity.getUniqueId());
        return until != null && Bukkit.getCurrentTick() <= until;
    }

    /**
     * @param stack    hat already removed from inventory; returned when done
     * @param homeSlot original slot
     */
    public void throwPad(Player owner, ItemStack stack, int homeSlot) {
        Location eye = owner.getEyeLocation();
        Vector direction = eye.getDirection();
        Location start = eye.clone().add(direction.clone().multiply(0.6)).subtract(0, 0.2, 0);
        Vector velocity = direction.clone().multiply(PAD_SPEED).add(new Vector(0, 0.12, 0));
        start.getWorld().playSound(start, Sound.ENTITY_SNOWBALL_THROW, 1f, 0.8f);
        new PadJob(owner, spawnDisplay(start), stack, homeSlot, start, velocity).begin();
    }

    /**
     * @param stack    hat already removed from inventory; returned when done
     * @param homeSlot original slot
     * @param onMiss   runs if nothing is hit
     */
    public void throwRazor(Player owner, ItemStack stack, int homeSlot, Runnable onMiss) {
        Location eye = owner.getEyeLocation();
        Vector direction = eye.getDirection();
        Location start = eye.clone().add(direction.clone().multiply(0.6)).subtract(0, 0.2, 0);
        Vector velocity = direction.clone().multiply(RAZOR_SPEED);
        start.getWorld().playSound(start, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 1.4f);
        new RazorJob(owner, spawnDisplay(start), stack, homeSlot, start, velocity, onMiss).begin();
    }

    private ItemDisplay spawnDisplay(Location at) {
        return at.getWorld().spawn(at, ItemDisplay.class, display -> {
            display.setItemStack(hat.create());
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            display.setPersistent(false);
            display.setInterpolationDuration(1);
            display.setTeleportDuration(1);
        });
    }

    /**
     * Rotates and scales about the hat's centre, placed at {@code centerAt} (null = origin). Interpolates over one
     * tick.
     */
    public static void pose(ItemDisplay display, Quaternionf rotation, Vector3f scale, Vector3f centerAt) {
        Vector3f offset = new Vector3f(HAT_CENTER).mul(scale).rotate(rotation).negate();
        if (centerAt != null) offset.add(centerAt);
        display.setInterpolationDelay(0);
        display.setTransformation(new Transformation(offset, rotation, scale, new Quaternionf()));
    }

    /** Returns to the original slot, any slot, or holds it. */
    private static void giveBack(Player owner, ItemStack item, int homeSlot) {
        WeaponReturns.give(owner, item, homeSlot);
    }

    /** Drops via {@link SafeDrop}. */
    private static void drop(Location at, ItemStack item, Player owner) {
        SafeDrop.drop(at, item, owner);
    }

    private abstract class Job extends BukkitRunnable {
        final Player owner;
        final ItemDisplay display;
        private final int homeSlot;
        /** Held hat item, null once returned. */
        private ItemStack stack;

        Job(Player owner, ItemDisplay display, ItemStack stack, int homeSlot) {
            this.owner = owner;
            this.display = display;
            this.stack = stack;
            this.homeSlot = homeSlot;
        }

        void begin() {
            jobs.add(this);
            thrown.add(owner.getUniqueId());
            runTaskTimer(plugin, 0L, 1L);
        }

        /** @return false when done */
        abstract boolean step();

        @Override
        public void run() {
            // stop if the display is gone
            if (!display.isValid() || !step()) stop(false);
        }

        /** Ends the throw; drops the hat if {@code dropHere} or the owner is gone. */
        void stop(boolean dropHere) {
            try {
                cancel();
            } catch (IllegalStateException ignored) {
                // never scheduled
            }
            Location at = display.getLocation();
            display.remove();
            jobs.remove(this);
            thrown.remove(owner.getUniqueId());

            ItemStack item = stack;
            stack = null;
            if (item == null) return;

            Player current = Bukkit.getPlayer(owner.getUniqueId());
            if (dropHere || current == null || !current.isOnline() || current.isDead()) {
                drop(at, item, current != null ? current : owner);
            } else {
                giveBack(current, item, homeSlot);
            }
        }
    }

    private final class PadJob extends Job {
        private final World world;
        private final Location pos;
        private final Vector velocity;

        private int ticks = 0;
        private float spin = 0f;

        private final Location origin;

        private boolean landed = false;
        /** Stopped mid-air. */
        private boolean frozen = false;
        private double landX;
        private double landY;
        private double landZ;
        private int restTicks = 0;

        PadJob(Player owner, ItemDisplay display, ItemStack stack, int homeSlot, Location start, Vector velocity) {
            super(owner, display, stack, homeSlot);
            this.world = start.getWorld();
            this.pos = start.clone();
            this.origin = start.clone();
            this.velocity = velocity;
        }

        @Override
        boolean step() {
            return landed ? rest() : fly();
        }

        /** Freezes in place as a jump pad. */
        private boolean freeze() {
            landed = true;
            frozen = true;
            landX = pos.getX();
            landZ = pos.getZ();
            landY = pos.getY() - 0.125 * PAD_SCALE; // pad floor sits just under the hat
            pose(display, new Quaternionf().rotationY((float) Math.toRadians(spin)), new Vector3f(PAD_SCALE), null);
            display.teleport(pos);
            world.playSound(pos, Sound.BLOCK_SLIME_BLOCK_PLACE, 1f, 1.2f);
            world.spawnParticle(Particle.ITEM_SLIME, pos, 10, 0.3, 0.2, 0.3, 0.0);
            return true;
        }

        private boolean fly() {
            if (++ticks > PAD_MAX_FLIGHT_TICKS) return false;

            velocity.setY(velocity.getY() - PAD_GRAVITY);
            double distance = velocity.length();
            RayTraceResult hit = distance > 1e-6
                    ? world.rayTraceBlocks(pos, velocity.clone().normalize(), distance, FluidCollisionMode.NEVER, true)
                    : null;

            if (hit != null && hit.getHitBlockFace() != null) {
                Vector at = hit.getHitPosition();
                BlockFace face = hit.getHitBlockFace();
                if (face == BlockFace.UP) {
                    landed = true;
                    landX = at.getX();
                    landY = at.getY();
                    landZ = at.getZ();
                    pose(display, new Quaternionf().rotationY((float) Math.toRadians(spin)),
                            new Vector3f(PAD_SCALE), null);
                    display.teleport(new Location(world, landX, landY + 0.125 * PAD_SCALE, landZ));
                    world.playSound(at.toLocation(world), Sound.BLOCK_SLIME_BLOCK_PLACE, 1f, 1.2f);
                    return true;
                }
                // bounce off walls and ceilings
                Vector normal = face.getDirection();
                pos.set(at.getX() + normal.getX() * 0.1, at.getY() + normal.getY() * 0.1, at.getZ() + normal.getZ() * 0.1);
                velocity.subtract(normal.clone().multiply(2 * velocity.dot(normal))).multiply(0.4);
                world.playSound(pos, Sound.BLOCK_SLIME_BLOCK_HIT, 0.6f, 1.2f);
            } else {
                pos.add(velocity);
            }
            if (pos.getY() < world.getMinHeight()) return false;

            // too far: freeze here
            if (pos.distanceSquared(origin) > FREEZE_DISTANCE * FREEZE_DISTANCE) {
                return freeze();
            }

            spin += 40f;
            pose(display, new Quaternionf().rotationY((float) Math.toRadians(spin)),
                    new Vector3f(PAD_SCALE), null);
            display.teleport(pos);
            return true;
        }

        private boolean rest() {
            if (++restTicks > PAD_LIFETIME_TICKS) {
                int now = Bukkit.getCurrentTick();
                lastBounce.values().removeIf(tick -> now - tick > 40);
                world.playSound(new Location(world, landX, landY, landZ), Sound.BLOCK_SLIME_BLOCK_BREAK, 1f, 1.2f);
                world.spawnParticle(Particle.ITEM_SLIME, landX, landY + 0.2, landZ, 12, 0.3, 0.1, 0.3, 0.0);
                return false;
            }

            bounceEntities(); // the hat stays still
            return true;
        }

        /** Launches anything on the pad. Crouching skips it. */
        private void bounceEntities() {
            int now = Bukkit.getCurrentTick();
            lastBounce.values().removeIf(tick -> now - tick > 40);
            noFallUntil.values().removeIf(tick -> tick < now);

            double below = frozen ? FROZEN_ZONE_BELOW : 0.1;
            double half = frozen ? PAD_HALF_WIDTH + 0.25 : PAD_HALF_WIDTH;
            BoundingBox zone = new BoundingBox(
                    landX - half, landY - below, landZ - half,
                    landX + half, landY + PAD_ZONE_HEIGHT, landZ + half);

            for (Entity entity : world.getNearbyEntities(zone, e -> e instanceof LivingEntity && !(e instanceof ArmorStand))) {
                LivingEntity living = (LivingEntity) entity;
                if (AbilityZone.contains(living)) continue; // no abilities in spawn
                if (living instanceof Player player
                        && (player.isSneaking() || player.getGameMode() == GameMode.SPECTATOR)) continue;

                if (frozen && living.getVelocity().getY() > FROZEN_MAX_RISE) continue;

                Integer last = lastBounce.get(living.getUniqueId());
                if (last != null && now - last < BOUNCE_COOLDOWN_TICKS) continue;
                lastBounce.put(living.getUniqueId(), now);

                Vector velocity = living.getVelocity();
                velocity.setY(VERTICAL_BOOST);
                // push forward on top of existing speed
                Vector facing = living.getLocation().getDirection().setY(0);
                if (HORIZONTAL_BOOST > 0 && facing.lengthSquared() > 1.0E-6) {
                    Vector push = facing.normalize().multiply(HORIZONTAL_BOOST);
                    double x = velocity.getX() + push.getX();
                    double z = velocity.getZ() + push.getZ();
                    double speed = Math.sqrt(x * x + z * z);
                    if (speed > MAX_HORIZONTAL_SPEED) {
                        x *= MAX_HORIZONTAL_SPEED / speed;
                        z *= MAX_HORIZONTAL_SPEED / speed;
                    }
                    velocity.setX(x).setZ(z);
                }
                living.setVelocity(velocity);
                living.setFallDistance(0f);
                noFallUntil.put(living.getUniqueId(), now + BOUNCE_NO_FALL_TICKS);

                Location feet = living.getLocation();
                world.playSound(feet, Sound.ENTITY_SLIME_JUMP, 1f, 1.1f);
                world.spawnParticle(Particle.ITEM_SLIME, feet.clone().add(0, 0.1, 0), 8, 0.3, 0.05, 0.3, 0.0);
            }
        }
    }

    private final class RazorJob extends Job {
        private final World world;
        private final Location pos;
        private final Vector velocity;
        private final Runnable onMiss;

        private int ticks = 0;
        private float spin = 0f;

        private LivingEntity victim = null;
        private int stuckTicks = 0;

        RazorJob(Player owner, ItemDisplay display, ItemStack stack, int homeSlot, Location start, Vector velocity,
                 Runnable onMiss) {
            super(owner, display, stack, homeSlot);
            this.world = start.getWorld();
            this.pos = start.clone();
            this.velocity = velocity;
            this.onMiss = onMiss;
        }

        @Override
        boolean step() {
            return victim == null ? fly() : stick();
        }

        private boolean fly() {
            if (++ticks > RAZOR_MAX_FLIGHT_TICKS) return miss();

            velocity.setY(velocity.getY() - RAZOR_GRAVITY);
            double distance = velocity.length();
            RayTraceResult hit = world.rayTrace(pos, velocity.clone().normalize(), distance,
                    FluidCollisionMode.NEVER, true, RAZOR_RAY_SIZE, e -> Targets.canTarget(owner, e));

            if (hit != null) {
                if (hit.getHitEntity() instanceof LivingEntity living) {
                    victim = living;
                    stuckTicks = 0;
                    world.playSound(living.getLocation(), Sound.ITEM_SHIELD_BREAK, 1f, 1.6f);
                    return true;
                }
                Location at = hit.getHitPosition().toLocation(world);
                world.playSound(at, Sound.ITEM_SHIELD_BLOCK, 1f, 1.4f);
                world.spawnParticle(Particle.CRIT, at, 10, 0.1, 0.1, 0.1, 0.2);
                return miss();
            }

            pos.add(velocity);
            spin += 70f;
            pose(display, new Quaternionf().rotationY((float) Math.toRadians(spin)),
                    new Vector3f(RAZOR_SCALE), null);
            display.teleport(pos);
            world.spawnParticle(Particle.CRIT, pos, 1, 0.05, 0.05, 0.05, 0.0);
            return true;
        }

        private boolean miss() {
            if (owner.isOnline() && onMiss != null) onMiss.run();
            return false;
        }

        private boolean stick() {
            if (!owner.isOnline() || Targets.isGone(victim) || ++stuckTicks > RAZOR_STICK_TICKS) return false;

            spin += 55f;
            Location head = victim.getLocation().add(0, victim.getHeight() + 0.125 * RAZOR_SCALE, 0);
            pose(display, new Quaternionf().rotationY((float) Math.toRadians(spin)),
                    new Vector3f(RAZOR_SCALE), null);
            display.teleport(head);

            if ((stuckTicks - 1) % RAZOR_HIT_INTERVAL == 0) {
                deaths.mark(victim, owner, hat);
                TrueDamage.of(RAZOR_DAMAGE).attacker(owner).apply(victim);
                world.playSound(head, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 1.6f);
                world.spawnParticle(Particle.CRIT, head, 8, 0.3, 0.2, 0.3, 0.2);
            }
            return true;
        }
    }
}
