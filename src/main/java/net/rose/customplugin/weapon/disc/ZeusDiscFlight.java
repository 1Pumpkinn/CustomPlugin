package net.rose.customplugin.weapon.disc;

import net.rose.customplugin.feature.forge.enchant.Horizon;
import net.rose.customplugin.api.damage.AbilityDamage;
import net.rose.customplugin.api.damage.DeathMessages;
import net.rose.customplugin.api.damage.ShieldBlocking;
import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.weapon.hat.HatEffects;
import net.rose.customplugin.weapon.zeusdisc.ZeusLightning;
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
 * One disc throw: flies straight, ricochets, then returns (pathing around corners).
 *
 * <p>The disc is an {@link ItemDisplay}. The real item is held here and always returned or dropped when the
 * flight ends.
 */
public final class ZeusDiscFlight {
    private static final double WIDTH = 0.6;
    private static final double THROW_SPEED = 1.6;
    private static final double SPAWN_FORWARD = 0.5;
    /** Outbound range in blocks. */
    private static final double BASE_RANGE = 6.0;
    /** Range added per ricochet. */
    private static final double RICOCHET_RANGE_BONUS = 5.0;
    private static final int MAX_RICOCHETS = 50;
    /** Max outbound ticks before returning. */
    private static final int MAX_OUTBOUND_TICKS = 120;
    private static final double BOUNCE_SPEED_RETAIN = 0.6;
    private static final double MIN_BOUNCE_SPEED = 0.7;
    private static final int BOUNCE_COOLDOWN_TICKS = 3;
    private static final double RETURN_SPEED = 1.5;
    private static final double RETURN_TURN_RATE = 0.35;
    private static final double CATCH_DISTANCE = 1.4;
    /** Orbit radius while the owner's inventory is full. */
    private static final double ORBIT_RADIUS = 1.5;
    private static final float ORBIT_RADIANS_PER_TICK = 0.35f;
    private static final double HIT_MARGIN = 0.3;
    /** Extra range after the first outbound hit. */
    private static final double HIT_EXTRA_RANGE = 4.0;
    /** Max return time (60s). */
    private static final int MAX_LIFETIME_TICKS = 1200;
    /** In half hearts; equals an iron sword with Sharpness V. */
    private static final double DISC_DAMAGE = 9.0;
    private static final double KNOCKBACK = 0.4;
    private static final double FLIGHT_DIR_SMOOTHING = 0.5;
    /** Ticks stuck before snapping to a free cell. */
    private static final int STUCK_TICKS = 5;
    private static final double STUCK_EPSILON_SQ = 0.02 * 0.02;
    /** Ticks between path re-plans without line of sight. */
    private static final int REPATH_INTERVAL = 8;
    /** Re-plan early if the owner moves this far (squared). */
    private static final double REPATH_GOAL_DRIFT_SQ = 4.0;
    /** Waypoints to look ahead when cutting corners. */
    private static final int PATH_LOOKAHEAD = 8;
    private static final double WAYPOINT_REACHED_SQ = 0.5 * 0.5;
    /** Drops the disc after 10s without getting closer to the owner. */
    private static final int NO_PROGRESS_DROP_TICKS = 200;
    /** Minimum improvement that counts as progress. */
    private static final double PROGRESS_EPSILON = 0.25;

    /** Hat model size in flight. */
    private static final float UPRIGHT_SCALE = 1.0f;

    private static final float SPIN_RADIANS_PER_TICK = (float) Math.toRadians(70.0);
    private static final double MAX_FLIGHT_PITCH = 75.0;
    /** Sprite is 14/16 pixels wide; scale to {@link #WIDTH}. */
    private static final float SCALE = (float) (WIDTH / (14.0 / 16.0));

    /** Blocks that stop the disc instead of bouncing it. */
    private static final Set<Material> NO_RICOCHET =
            Set.of(
                    Material.SLIME_BLOCK,
                    Material.HONEY_BLOCK);

    private final JavaPlugin plugin;
    /** Null for the Hat. */
    private final ZeusLightning lightning;
    private final DeathMessages deaths;
    private final String deathKey;
    /** Level spinning 3D model (Hat) instead of a tilted sprite. */
    private final boolean upright;
    /** Speed multiplier (1.0 = Zeus Disc). */
    private final double speedScale;
    private final Consumer<ZeusDiscFlight> onEnd;
    /** Null for the Zeus Disc and Hat. */
    private final DiscHooks hooks;
    private final UUID ownerId;
    private final World world;
    private final int homeSlot;
    private final boolean primed;
    /** Targets hit this leg; cleared on turnaround. */
    private final Set<UUID> hitThisLeg = new HashSet<>();
    /** Targets already struck by lightning this throw. */
    private final Set<UUID> struck = new HashSet<>();
    /** Whether the hit range bonus was used. */
    private boolean rangeExtended;

    private ItemStack stack;
    private ItemDisplay display;
    private BukkitTask task;

    private Vector pos;
    private Vector velocity;
    private Vector flightDir;
    private float spin;

    private boolean returning;
    /** Circling the owner until a slot frees. */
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
        this.rangeLeft += Horizon.extraRange(plugin, stack);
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
            // don't leave an untracked display behind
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
            // never lose the disc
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
        // don't exceed the remaining range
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
        hitThisLeg.clear(); // the return can hit again
        world.playSound(
                location(pos), Sound.ITEM_TRIDENT_THROW, SoundCategory.PLAYERS, 0.3f, 1.8f);
    }

    private void tickReturn(Player owner) {
        Vector from = pos.clone();
        if (DiscPathfinder.pointBlocked(world, from)) {
            // move out of a block first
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
            // plan a route as soon as sight is lost
            ticksSinceRepath = REPATH_INTERVAL;
        } else {
            ticksSinceRepath++;
            boolean due =
                    ticksSinceRepath >= REPATH_INTERVAL
                            || target.distanceSquared(pathGoal) > REPATH_GOAL_DRIFT_SQ
                            || (path.isEmpty() && ticksSinceRepath >= 3);
            if (due) repath(from, target);
            if (path.isEmpty()) {
                // No route: wait, and drop if it stays that way.
                velocity = new Vector();
                trackProgress(from.distance(target));
                return;
            }
            // cut corners to the furthest reachable waypoint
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

        // any progress resets the stuck timer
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
            // Stop at the surface, slide along it, and re-plan next tick.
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
                // wedged: snap to a free cell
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
        // velocity = actual movement, used for hits and knockback
        velocity = end.clone().subtract(from);
        hitEntitiesAlong(owner, from, end);
        moveTo(end);
    }

    /** Whether the old slot or any storage slot is free. */
    private boolean hasRoom(Player owner) {
        PlayerInventory inventory = owner.getInventory();
        ItemStack occupant = inventory.getItem(homeSlot);
        return occupant == null || occupant.isEmpty() || inventory.firstEmpty() != -1;
    }

    /** Circles the owner without hitting until there's room. */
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
            // wall in the way: circle closer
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

    /** Estimated path distance left to the owner. */
    private double pathRemaining(Vector from, Vector target) {
        Vector last = from;
        double total = 0.0;
        for (int i = pathIndex; i < path.size(); i++) {
            total += last.distance(path.get(i));
            last = path.get(i);
        }
        return total + last.distance(target);
    }

    /** Drops the disc and returns true after {@link #NO_PROGRESS_DROP_TICKS} without progress. */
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
            if (entity instanceof LivingEntity living && Targets.canTarget(owner, living)) {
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
            if (!returning) beginReturn(); // shield: no damage or lightning
            return;
        }
        double before = target.getHealth();
        deaths.mark(target, owner, deathKey);
        // Normal hit: armor, enchants and i-frames apply.
        DamageSource source = DamageSource.builder(DamageType.PLAYER_ATTACK)
                .withCausingEntity(owner).withDirectEntity(owner).build();
        AbilityDamage.apply(target, DISC_DAMAGE, source);
        boolean landed = target.isDead() || target.getHealth() < before;
        if (landed) applyKnockback(target);
        if (!returning && !rangeExtended) {
            rangeExtended = true;
            rangeLeft += HIT_EXTRA_RANGE; // extend range after a hit
        }
        world.playSound(
                target.getLocation(), Sound.ITEM_TRIDENT_HIT, SoundCategory.PLAYERS, 1.0f, 1.0f);

        if (hooks != null) hooks.onHit(owner, target);

        // Lightning procs on every hit, even if the disc damage is absorbed.
        // passive chain lightning
        if (lightning == null) return;
        lightning.chain(owner, target);
        // primed throw: strike each target once
        if (primed && struck.add(target.getUniqueId())) {
            lightning.strike(owner, target);
        }
    }

    /** Flight direction, for shield checks. */
    private Vector shieldDirection(LivingEntity target) {
        if (velocity.lengthSquared() > 1.0E-6) return velocity.clone().normalize();
        return target.getLocation().toVector().subtract(pos);
    }

    /** Vanilla-like knockback along the flight. */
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
        // smooth so bounces don't snap the tilt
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
            // Level and spinning; never tilts or turns.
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
        // lay the sprite flat first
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

    /** Ends the flight: returns the disc to the owner, or drops it if they're dead or offline. */
    public void end() {
        finish(false);
    }

    /** Drops a permanently stuck disc where it is. */
    private void dropInPlace() {
        finish(true);
    }

    private void finish(boolean dropHere) {
        if (finished) return;
        finished = true;
        // finally: the item must be returned even if cleanup or a hook throws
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
        // full inventory: wait for room
        WeaponReturns.give(owner, disc, homeSlot);
    }

    /** Drops via {@link SafeDrop}. */
    private static void drop(Location at, ItemStack disc, Player owner) {
        SafeDrop.drop(at, disc, owner);
    }
}
