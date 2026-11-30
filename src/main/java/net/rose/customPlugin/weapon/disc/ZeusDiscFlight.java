package net.rose.customPlugin.weapon.disc;

import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.ShieldBlocking;
import net.rose.customPlugin.api.target.Targets;
import net.rose.customPlugin.weapon.hat.HatEffects;
import net.rose.customPlugin.weapon.zeusdisc.ZeusLightning;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.BlockFace;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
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
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * One throw of the disc: out in a straight line, ricochet off walls, then fly home to the thrower,
 * around corners if it has to.
 * Ported from the ElementSMPRefined throwing disc (same numbers).
 * <p>
 * Bukkit has no custom entities, so the disc is an {@link ItemDisplay} that this class moves every
 * tick. While it flies the real item is not in anyone's inventory; it is held here (the flight) and is always handed back or dropped when the flight ends, whatever the reason.
 */
public final class ZeusDiscFlight {
    private static final double WIDTH = 0.6;
    private static final double THROW_SPEED = 1.6;
    private static final double SPAWN_FORWARD = 0.5;
    /** Blocks the disc flies on the way out before it turns around. */
    private static final double BASE_RANGE = 6.0;
    /** Extra blocks of range added on every ricochet (stacks with whatever range is left). */
    private static final double RICOCHET_RANGE_BONUS = 5.0;
    private static final int MAX_RICOCHETS = 50;
    /** Safety net: after this many ticks in the air the disc stops bouncing and comes home. */
    private static final int MAX_OUTBOUND_TICKS = 120;
    private static final double BOUNCE_SPEED_RETAIN = 0.6;
    private static final double MIN_BOUNCE_SPEED = 0.7;
    private static final int BOUNCE_COOLDOWN_TICKS = 3;
    private static final double RETURN_SPEED = 1.5;
    private static final double RETURN_TURN_RATE = 0.35;
    private static final double CATCH_DISTANCE = 1.4;
    /** Blocks from the owner's centre the disc circles at while their inventory is full. */
    private static final double ORBIT_RADIUS = 1.5;
    private static final float ORBIT_RADIANS_PER_TICK = 0.35f;
    private static final double HIT_MARGIN = 0.3;
    /** Extra blocks the disc keeps flying forward after it hits something on the way out (once per throw). */
    private static final double HIT_EXTRA_RANGE = 4.0;
    /** Hard backstop: max ticks spent flying home (60s). Time spent on the way out never counts towards it. */
    private static final int MAX_LIFETIME_TICKS = 1200;
    /** Damage of the disc itself, in half hearts: the same as an iron sword with Sharpness V (or a diamond sword with Sharpness III). */
    private static final double DISC_DAMAGE = 9.0;
    private static final double KNOCKBACK = 0.4;
    private static final double FLIGHT_DIR_SMOOTHING = 0.5;
    /** Ticks without real movement on the way home before the disc is snapped back to a free cell. */
    private static final int STUCK_TICKS = 5;
    private static final double STUCK_EPSILON_SQ = 0.02 * 0.02;
    /** How often (ticks) the return path is re-planned while the owner isn't in line of sight. */
    private static final int REPATH_INTERVAL = 8;
    /** Re-plan early if the owner moved this far (squared blocks) from where the path was aimed. */
    private static final double REPATH_GOAL_DRIFT_SQ = 4.0;
    /** How many waypoints ahead the disc looks when cutting corners. */
    private static final int PATH_LOOKAHEAD = 8;
    private static final double WAYPOINT_REACHED_SQ = 0.5 * 0.5;
    /**
     * If the disc makes no progress towards the owner for this long (10s) it gives up and drops on the
     * ground where it is. A disc that is still actively getting closer never drops, however long the detour.
     */
    private static final int NO_PROGRESS_DROP_TICKS = 200;
    /** The remaining route has to shrink by at least this much (blocks) to count as progress. */
    private static final double PROGRESS_EPSILON = 0.25;

    /** Size of the hat model while it flies (1.0 = as big as the one worn on the head). */
    private static final float UPRIGHT_SCALE = 1.0f;

    private static final float SPIN_RADIANS_PER_TICK = (float) Math.toRadians(70.0);
    private static final double MAX_FLIGHT_PITCH = 75.0;
    /** The sprite is 14 of its 16 pixels wide, so scale it up until the disc is {@link #WIDTH}. */
    private static final float SCALE = (float) (WIDTH / (14.0 / 16.0));

    /** Blocks the disc never bounces off (it just stops and comes back). */
    private static final Set<Material> NO_RICOCHET =
            Set.of(
                    Material.SLIME_BLOCK,
                    Material.HONEY_BLOCK);

    private final JavaPlugin plugin;
    /** Null for a disc without lightning (the Hat). */
    private final ZeusLightning lightning;
    private final DeathMessages deaths;
    private final String deathKey;
    /** A 3D model that stays level and just spins on the spot (the Hat), instead of a flat sprite tilted along its flight. */
    private final boolean upright;
    /** Multiplies every speed of the flight: 1.0 is the Zeus Disc, lower is slower. */
    private final double speedScale;
    private final Consumer<ZeusDiscFlight> onEnd;
    /** Null for the Zeus Disc and the Hat. */
    private final DiscHooks hooks;
    private final UUID ownerId;
    private final World world;
    private final int homeSlot;
    private final boolean primed;
    /** Everything the disc has hit on the current leg (out or home); each target is hit once per leg, and the set is cleared when the disc turns around. */
    private final Set<UUID> hitThisLeg = new HashSet<>();
    /** Entities already struck by lightning on this throw (a primed throw strikes each one once). */
    private final Set<UUID> struck = new HashSet<>();
    /** Set once the disc has had its extra range for hitting something on the way out. */
    private boolean rangeExtended;

    private ItemStack stack;
    private ItemDisplay display;
    private BukkitTask task;

    private Vector pos;
    private Vector velocity;
    private Vector flightDir;
    private float spin;

    private boolean returning;
    /** Home but nowhere to go: the disc circles the owner until a slot frees up. */
    private boolean orbiting;
    private float orbitAngle;
    private boolean finished;
    private int age;
    private int returnTicks;
    private int ricochets;
    private int lastBounceAge = -1000;
    private double rangeLeft = BASE_RANGE;
    private Vector heading = new Vector();
    private Vector pathGoal = new Vector();
    private List<Vector> path = List.of();
    private int pathIndex;
    private int ticksSinceRepath;
    private int noProgressTicks;
    private double bestRemaining = Double.MAX_VALUE;
    private int stuckTicks;

    private ZeusDiscFlight(
            JavaPlugin plugin,
            ZeusLightning lightning,
            DeathMessages deaths,
            Consumer<ZeusDiscFlight> onEnd,
            Player owner,
            ItemStack stack,
            int homeSlot,
            boolean primed,
            String deathKey,
            boolean upright,
            double speedScale,
            DiscHooks hooks) {
        this.hooks = hooks;
        this.plugin = plugin;
        this.lightning = lightning;
        this.deaths = deaths;
        this.deathKey = deathKey;
        this.upright = upright;
        this.speedScale = speedScale;
        this.onEnd = onEnd;
        this.ownerId = owner.getUniqueId();
        this.stack = stack;
        this.homeSlot = homeSlot;
        this.primed = primed;
        this.world = owner.getWorld();
    }

    public static ZeusDiscFlight launch(
            JavaPlugin plugin,
            ZeusLightning lightning,
            DeathMessages deaths,
            Consumer<ZeusDiscFlight> onEnd,
            Player owner,
            ItemStack stack,
            int homeSlot,
            boolean primed,
            String deathKey,
            boolean upright,
            double speedScale,
            DiscHooks hooks) {
        ZeusDiscFlight disc = new ZeusDiscFlight(
                plugin, lightning, deaths, onEnd, owner, stack, homeSlot, primed, deathKey, upright, speedScale, hooks);
        try {
            disc.start(owner);
        } catch (Throwable t) {
            // The caller puts the item back; the display it never got to track must not stay in the world.
            if (disc.display != null && disc.display.isValid()) disc.display.remove();
            throw t;
        }
        return disc;
    }

    public UUID ownerId() {
        return ownerId;
    }

    private void start(Player owner) {
        Location eye = owner.getEyeLocation();
        Vector look = eye.getDirection().normalize();
        Vector start = eye.toVector().add(look.clone().multiply(SPAWN_FORWARD));

        RayTraceResult obstruction =
                world.rayTraceBlocks(eye, look, SPAWN_FORWARD, FluidCollisionMode.NEVER, true);
        if (obstruction != null && obstruction.getHitBlock() != null) {
            start = obstruction.getHitPosition().subtract(look.clone().multiply(0.05));
        }

        this.pos = start;
        this.velocity = look.clone().multiply(THROW_SPEED * speedScale);
        this.flightDir = look.clone();

        int smoothing = Math.max(2, Math.min(5, owner.getPing() / 50));
        ItemStack shown = stack.clone();
        shown.setAmount(1);
        this.display =
                world.spawn(
                        location(pos),
                        ItemDisplay.class,
                        d -> {
                            d.setItemStack(shown);
                            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                            d.setBillboard(Display.Billboard.FIXED);
                            d.setBrightness(new Display.Brightness(15, 15));
                            d.setTeleportDuration(smoothing);
                            d.setInterpolationDuration(1);
                            d.setPersistent(false);
                            d.setInvulnerable(true);
                        });
        updateDisplay();

        world.playSound(
                owner.getLocation(), Sound.ITEM_TRIDENT_THROW, SoundCategory.PLAYERS, 1.0f, 1.0f);
        this.task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::safeTick, 1L, 1L);
    }

    private void safeTick() {
        if (finished) return;
        try {
            tick();
        } catch (Throwable t) {
            // Whatever went wrong, the disc must not be lost.
            plugin.getLogger().log(Level.SEVERE, "Throwing disc tick failed", t);
            end();
        }
    }

    private void tick() {
        age++;
        spin = (spin + SPIN_RADIANS_PER_TICK) % (float) (Math.PI * 2.0);
        Player owner = Bukkit.getPlayer(ownerId);
        if (owner == null
                || !owner.isOnline()
                || owner.isDead()
                || !owner.getWorld().equals(world)
                || returnTicks > MAX_LIFETIME_TICKS
                || !display.isValid()
                || !world.isChunkLoaded(pos.getBlockX() >> 4, pos.getBlockZ() >> 4)) {
            end();
            return;
        }
        if (returning) {
            if (orbiting) {
                tickOrbit(owner);
                return;
            }
            returnTicks++;
            tickReturn(owner);
        } else {
            tickOutbound(owner);
        }
    }

    private void tickOutbound(Player owner) {
        double speed = velocity.length();
        if (speed < 1.0E-3) {
            beginReturn();
            return;
        }
        Vector from = pos.clone();
        Vector dir = velocity.clone().multiply(1.0 / speed);
        // Never fly further than the range that is left, so the throw is exactly BASE_RANGE blocks.
        double travel = Math.min(speed, rangeLeft);

        RayTraceResult hit =
                world.rayTraceBlocks(
                        location(from), dir, travel, FluidCollisionMode.NEVER, true);
        boolean blocked = hit != null && hit.getHitBlock() != null;
        Vector end = blocked ? hit.getHitPosition().clone() : from.clone().add(dir.multiply(travel));

        hitEntitiesAlong(owner, from, end);
        rangeLeft -= from.distance(end);
        moveTo(end);

        if (blocked) {
            onBlockHit(owner, hit);
        } else if (rangeLeft <= 1.0E-6 || age > MAX_OUTBOUND_TICKS) {
            beginReturn();
        }
    }

    private void onBlockHit(Player owner, RayTraceResult hit) {
        world.playSound(
                location(pos), Sound.ITEM_TRIDENT_HIT_GROUND, SoundCategory.PLAYERS, 1.0f, 1.0f);
        Material type = hit.getHitBlock().getType();
        BlockFace face = hit.getHitBlockFace();
        if (face == null
                || isNoRicochet(type)
                || ricochets >= MAX_RICOCHETS
                || age - lastBounceAge < BOUNCE_COOLDOWN_TICKS) {
            velocity = new Vector();
            beginReturn();
            return;
        }
        lastBounceAge = age;
        Vector normal = face.getDirection();
        Vector reflected =
                velocity.clone().subtract(normal.clone().multiply(2.0 * velocity.dot(normal)));
        reflected.multiply(BOUNCE_SPEED_RETAIN);
        double minBounce = MIN_BOUNCE_SPEED * speedScale;
        if (reflected.length() < minBounce) {
            reflected = reflected.normalize().multiply(minBounce);
        }
        velocity = reflected;
        moveTo(pos.clone().add(normal.multiply(0.1)));
        ricochets++;
        rangeLeft += RICOCHET_RANGE_BONUS;

        world.spawnParticle(Particle.CRIT, location(pos), 4, 0.05, 0.05, 0.05, 0.15);
    }

    private static boolean isNoRicochet(Material type) {
        return NO_RICOCHET.contains(type)
                || Tag.WOOL.isTagged(type)
                || Tag.WOOL_CARPETS.isTagged(type)
                || Tag.BEDS.isTagged(type);
    }

    private void beginReturn() {
        returning = true;
        returnTicks = 0;
        heading = velocity.clone();
        stuckTicks = 0;
        path = List.of();
        pathIndex = 0;
        noProgressTicks = 0;
        bestRemaining = Double.MAX_VALUE;
        ticksSinceRepath = REPATH_INTERVAL;
        hitThisLeg.clear(); // the way home gets its own hits
        world.playSound(
                location(pos), Sound.ITEM_TRIDENT_THROW, SoundCategory.PLAYERS, 0.3f, 1.8f);
    }

    private void tickReturn(Player owner) {
        Vector from = pos.clone();
        if (DiscPathfinder.pointBlocked(world, from)) {
            // Ended up inside a block (ricochet at a corner, etc.): put the disc back in open space first.
            Vector snapped = DiscPathfinder.freeCentre(world, from);
            if (snapped != null) {
                pos = snapped;
                from = snapped.clone();
            }
        }
        Location ownerLocation = owner.getLocation();
        Vector target =
                new Vector(
                        ownerLocation.getX(),
                        ownerLocation.getY() + owner.getHeight() * 0.6,
                        ownerLocation.getZ());
        double distance = from.distance(target);
        if (distance <= CATCH_DISTANCE && DiscPathfinder.lineClear(world, from, target)) {
            if (!hasRoom(owner)) {
                orbiting = true;
                orbitAngle = (float) Math.atan2(from.getZ() - target.getZ(), from.getX() - target.getX());
                return;
            }
            world.playSound(
                    location(pos), Sound.ENTITY_ITEM_PICKUP, SoundCategory.PLAYERS, 0.5f, 1.5f);
            end();
            return;
        }

        Vector aim;
        boolean clearToOwner = DiscPathfinder.sweep(world, from, target) == null;
        if (clearToOwner) {
            aim = target;
            path = List.of();
            // The moment line of sight breaks, plan a route immediately.
            ticksSinceRepath = REPATH_INTERVAL;
        } else {
            ticksSinceRepath++;
            boolean due =
                    ticksSinceRepath >= REPATH_INTERVAL
                            || target.distanceSquared(pathGoal) > REPATH_GOAL_DRIFT_SQ
                            || (path.isEmpty() && ticksSinceRepath >= 3);
            if (due) repath(from, target);
            if (path.isEmpty()) {
                // No route right now: hold position, and give up (the item drops where the disc is) if it stays that way.
                velocity = new Vector();
                trackProgress(from.distance(target));
                return;
            }
            // Cut corners: skip ahead to the furthest upcoming waypoint the disc can fly to directly.
            int limit = Math.min(path.size() - 1, pathIndex + PATH_LOOKAHEAD);
            for (int i = limit; i > pathIndex; i--) {
                if (DiscPathfinder.sweep(world, from, path.get(i)) == null) {
                    pathIndex = i;
                    break;
                }
            }
            while (pathIndex < path.size() - 1
                    && from.distanceSquared(path.get(pathIndex)) < WAYPOINT_REACHED_SQ) {
                pathIndex++;
            }
            aim = path.get(pathIndex);
        }

        // Only give up when the disc is genuinely stuck: any real progress towards the owner resets the timer.
        if (trackProgress(aim == target ? distance : pathRemaining(from, target))) return;

        Vector toAim = aim.clone().subtract(from);
        double aimDistance = toAim.length();
        Vector desired =
                aimDistance < 1.0E-4 ? new Vector() : toAim.clone().multiply(RETURN_SPEED * speedScale / aimDistance);
        Vector steer = heading.clone().add(desired.clone().subtract(heading).multiply(RETURN_TURN_RATE));
        Vector move = (aim == target && steer.length() >= aimDistance) ? toAim : steer;

        Vector end = from.clone().add(move);
        DiscPathfinder.Hit hit = DiscPathfinder.sweep(world, from, end);
        if (hit != null) {
            // Never pass through a block: stop at the surface, slide along it with whatever movement is
            // left, and re-plan next tick.
            Vector normal = hit.face().getDirection();
            double total = move.length();
            double used = from.distance(hit.position());
            double remain = total > 1.0E-6 ? Math.max(0.0, 1.0 - used / total) : 0.0;
            Vector slide = move.clone().subtract(normal.clone().multiply(move.dot(normal))).multiply(remain);
            Vector slideStart = hit.position().clone().add(normal.clone().multiply(0.01));
            Vector slideEnd = slideStart.clone().add(slide);
            DiscPathfinder.Hit slideHit = DiscPathfinder.sweep(world, slideStart, slideEnd);
            end = slideHit != null ? slideHit.position() : slideEnd;
            steer = desired;
            ticksSinceRepath = REPATH_INTERVAL;
        }

        if (end.clone().subtract(from).lengthSquared() < STUCK_EPSILON_SQ) {
            if (++stuckTicks >= STUCK_TICKS) {
                // Wedged against geometry: snap to the middle of a free cell and carry on from there.
                Vector snapped = DiscPathfinder.freeCentre(world, end);
                if (snapped != null) end = snapped;
                steer = desired;
                stuckTicks = 0;
                ticksSinceRepath = REPATH_INTERVAL;
            }
        } else {
            stuckTicks = 0;
        }

        heading = steer;
        // The velocity is the real (collision-clamped) movement, which is what hits and knockback use.
        velocity = end.clone().subtract(from);
        hitEntitiesAlong(owner, from, end);
        moveTo(end);
    }

    /** Whether the disc could be handed back right now: its old slot is free, or any storage slot is. */
    private boolean hasRoom(Player owner) {
        PlayerInventory inventory = owner.getInventory();
        ItemStack occupant = inventory.getItem(homeSlot);
        return occupant == null || occupant.isEmpty() || inventory.firstEmpty() != -1;
    }

    /** Circles the owner (it does not hit anything) and is caught the moment there is room for it. */
    private void tickOrbit(Player owner) {
        if (hasRoom(owner)) {
            world.playSound(
                    location(pos), Sound.ENTITY_ITEM_PICKUP, SoundCategory.PLAYERS, 0.5f, 1.5f);
            end();
            return;
        }
        Location base = owner.getLocation();
        Vector centre = new Vector(base.getX(), base.getY() + owner.getHeight() * 0.6, base.getZ());
        orbitAngle = (orbitAngle + ORBIT_RADIANS_PER_TICK) % (float) (Math.PI * 2.0);
        Vector offset = new Vector(
                Math.cos(orbitAngle) * ORBIT_RADIUS, Math.sin(age * 0.15) * 0.25, Math.sin(orbitAngle) * ORBIT_RADIUS);
        Vector point = centre.clone().add(offset);
        DiscPathfinder.Hit hit = DiscPathfinder.sweep(world, centre, point);
        if (hit != null) {
            // A wall is in the way: circle closer in instead of going through it.
            point = hit.position().clone().subtract(offset.clone().normalize().multiply(0.1));
        }
        velocity = point.clone().subtract(pos);
        moveTo(point);
        if (age % 20 == 0) {
            owner.sendActionBar(Component.text("Inventory full: free a slot to catch your weapon", NamedTextColor.YELLOW));
        }
    }

    private void repath(Vector from, Vector target) {
        ticksSinceRepath = 0;
        pathGoal = target.clone();
        List<Vector> found = DiscPathfinder.findPath(world, from, target);
        if (found == null || found.isEmpty()) {
            path = List.of();
            pathIndex = 0;
            return;
        }
        path = found;
        pathIndex = 0;
    }

    /** Estimated distance still to fly: to the next waypoint, along the rest of the route, then to the owner. */
    private double pathRemaining(Vector from, Vector target) {
        Vector last = from;
        double total = 0.0;
        for (int i = pathIndex; i < path.size(); i++) {
            total += last.distance(path.get(i));
            last = path.get(i);
        }
        return total + last.distance(target);
    }

    /**
     * Records whether the disc got closer to the owner. Returns true (and drops the item where the disc
     * is) once it has gone {@link #NO_PROGRESS_DROP_TICKS} without improving on its best distance.
     */
    private boolean trackProgress(double remaining) {
        if (remaining < bestRemaining - PROGRESS_EPSILON) {
            bestRemaining = remaining;
            noProgressTicks = 0;
            return false;
        }
        if (++noProgressTicks > NO_PROGRESS_DROP_TICKS) {
            dropInPlace();
            return true;
        }
        return false;
    }

    private void hitEntitiesAlong(Player owner, Vector from, Vector to) {
        Vector segment = to.clone().subtract(from);
        double length = segment.length();
        BoundingBox sweep = BoundingBox.of(from, to).expand(HIT_MARGIN);

        List<LivingEntity> candidates = new ArrayList<>();
        for (Entity entity : world.getNearbyEntities(sweep)) {
            if (entity instanceof LivingEntity living && Targets.isValidTarget(owner, living)) {
                candidates.add(living);
            }
        }
        candidates.sort(
                Comparator.comparingDouble(e -> e.getLocation().toVector().distanceSquared(from)));

        for (LivingEntity target : candidates) {
            if (hitThisLeg.contains(target.getUniqueId())) continue;
            BoundingBox box = target.getBoundingBox().expand(HIT_MARGIN);
            boolean inside = box.contains(from);
            if (!inside
                    && (length < 1.0E-6
                            || box.rayTrace(from, segment.clone().multiply(1.0 / length), length)
                                    == null)) {
                continue;
            }
            damage(owner, target);
        }
    }

    private void damage(Player owner, LivingEntity target) {
        hitThisLeg.add(target.getUniqueId());
        if (target instanceof Player player && ShieldBlocking.tryBlock(player, shieldDirection(target), DISC_DAMAGE)) {
            if (!returning) beginReturn(); // the shield stops the disc: no damage, no lightning
            return;
        }
        double before = target.getHealth();
        deaths.mark(target, owner, deathKey);
        // A normal hit, not an ability: armor, enchantments, resistance and i-frames all apply to it.
        DamageSource source = DamageSource.builder(DamageType.PLAYER_ATTACK)
                .withCausingEntity(owner).withDirectEntity(owner).build();
        target.damage(DISC_DAMAGE, source);
        boolean landed = target.isDead() || target.getHealth() < before;
        if (landed) applyKnockback(target);
        if (!returning && !rangeExtended) {
            rangeExtended = true;
            rangeLeft += HIT_EXTRA_RANGE; // keeps flying forward a bit longer before it turns around
        }
        world.playSound(
                target.getLocation(), Sound.ITEM_TRIDENT_HIT, SoundCategory.PLAYERS, 1.0f, 1.0f);

        if (hooks != null) hooks.onHit(owner, target);

        // The lightning does not depend on the disc's own damage getting through (armor, absorption hearts
        // and invincibility frames can swallow it): every time the disc hits something, it procs.
        // Passive: chain lightning to nearby players.
        if (lightning == null) return;
        lightning.chain(owner, target);
        // Primed throw: everything the disc hits is struck by lightning (once per throw).
        if (primed && struck.add(target.getUniqueId())) {
            lightning.strike(owner, target);
        }
    }

    /** The way the disc is moving, for the shield's front-arc check. */
    private Vector shieldDirection(LivingEntity target) {
        if (velocity.lengthSquared() > 1.0E-6) return velocity.clone().normalize();
        return target.getLocation().toVector().subtract(pos);
    }

    /** Pushes the target along the disc's horizontal flight direction, like a vanilla knockback hit. */
    private void applyKnockback(LivingEntity target) {
        Vector horizontal = new Vector(velocity.getX(), 0.0, velocity.getZ());
        if (horizontal.lengthSquared() < 1.0E-6) return;
        AttributeInstance resistance = target.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        double strength = KNOCKBACK * (1.0 - (resistance == null ? 0.0 : resistance.getValue()));
        if (strength <= 0.0) return;
        Vector push = horizontal.normalize().multiply(strength);
        Vector current = target.getVelocity();
        double y = target.isOnGround() ? Math.min(0.4, current.getY() / 2.0 + strength) : current.getY();
        target.setVelocity(new Vector(current.getX() / 2.0 + push.getX(), y, current.getZ() / 2.0 + push.getZ()));
    }

    private void moveTo(Vector next) {
        pos = next;
        // Smooth the facing so a bounce doesn't snap the tilt.
        Vector target =
                velocity.lengthSquared() > 1.0E-6 ? velocity.clone().normalize() : flightDir;
        Vector blended =
                flightDir
                        .clone()
                        .add(target.clone().subtract(flightDir).multiply(FLIGHT_DIR_SMOOTHING));
        if (blended.lengthSquared() > 1.0E-6) flightDir = blended.normalize();
        updateDisplay();
    }

    private void updateDisplay() {
        if (upright) {
            // Level and spinning about its own centre. It never tilts or turns to face where it is going, so a
            // bounce or the turn for home is just a change of direction.
            HatEffects.pose(display, new Quaternionf().rotationY(spin), new Vector3f(UPRIGHT_SCALE), null);
            display.teleport(location(pos));
            return;
        }
        Quaternionf left = new Quaternionf();
        double horizontal = Math.hypot(flightDir.getX(), flightDir.getZ());
        if (horizontal > 1.0E-3) {
            float hx = (float) (flightDir.getX() / horizontal);
            float hz = (float) (flightDir.getZ() / horizontal);
            double pitch = Math.toDegrees(Math.atan2(flightDir.getY(), horizontal));
            pitch = Math.max(-MAX_FLIGHT_PITCH, Math.min(MAX_FLIGHT_PITCH, pitch));
            left.rotationAxis((float) Math.toRadians(-pitch), hz, 0f, -hx);
        }
        left.mul(new Quaternionf().rotationY(spin));
        // Lies the sprite flat before it is spun and tilted.
        Quaternionf right = new Quaternionf().rotationX((float) Math.toRadians(90.0));

        display.setTransformation(
                new Transformation(new Vector3f(), left, new Vector3f(SCALE), right));
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(1);
        display.teleport(location(pos));
    }

    private Location location(Vector at) {
        return new Location(world, at.getX(), at.getY(), at.getZ(), 0f, 0f);
    }

    /**
     * Ends the flight right now and gives the disc back: into the thrower's inventory (their old
     * slot if it is free), dropped at their feet if that is full, dropped where the disc is if the
     * thrower is dead or offline.
     */
    public void end() {
        finish(false);
    }

    /** Stuck for good (e.g. sealed off): the disc drops where it stopped instead of teleporting to the owner. */
    private void dropInPlace() {
        finish(true);
    }

    private void finish(boolean dropHere) {
        if (finished) return;
        finished = true;
        // The disc is handed back in a finally block: whatever the cleanup or a weapon's end hook throws, the item
        // must still reach its owner (or the ground). It used to be lost when one of them failed.
        ItemStack disc = stack;
        stack = null;
        try {
            if (task != null) task.cancel();
            if (display != null && display.isValid()) display.remove();
            onEnd.accept(this);
            if (hooks != null) {
                Player hookOwner = Bukkit.getPlayer(ownerId);
                if (hookOwner != null) hooks.onEnd(hookOwner);
            }
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "Throwing disc cleanup failed", t);
        } finally {
            if (disc != null) hand(disc, dropHere);
        }
    }

    private void hand(ItemStack disc, boolean dropHere) {
        Player owner = Bukkit.getPlayer(ownerId);
        if (dropHere) {
            drop(location(pos), disc, owner);
        } else if (owner == null || !owner.isOnline() || owner.isDead()) {
            drop(location(pos), disc, owner);
        } else {
            giveBack(owner, disc);
        }
    }

    private void giveBack(Player owner, ItemStack disc) {
        // Never dropped because the inventory is full: it waits for room instead.
        WeaponReturns.give(owner, disc, homeSlot);
    }

    /** Dropped on safe ground (see {@link SafeDrop}): a hole, the void or a block can no longer swallow the disc. */
    private static void drop(Location at, ItemStack disc, Player owner) {
        SafeDrop.drop(at, disc, owner);
    }
}
