package net.rose.customplugin.weapon.gridbreaker;

import net.rose.customplugin.api.damage.DeathMessages;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.motion.Glide;
import net.rose.customplugin.api.motion.Headroom;
import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Block;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.damage.DamageType;
import org.bukkit.Bukkit;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Gridbreaker dash and shockwave, using the resource pack's animated ring. */
public final class GridEffects {

    private static final int FRAMES = 9;

    private static final double HOP_FORWARD = 0.9;
    private static final double HOP_UP = 0.85;
    private static final int HANG_START = 7;            // ticks until the hop ends and the caster hangs
    private static final int LAUNCH_TICK = 18;
    private static final double LAUNCH_SPEED = 2.0;     // blocks per tick
    private static final int LAUNCH_TICKS = 12;         // ~24 blocks max
    private static final float LAUNCH_MIN_PITCH = -45;  // max upward aim (negative is up)
    private static final float DASH_RING_SIZE = 2.6f;
    private static final int DASH_TIMEOUT = 120;
    private static final String GLIDE_ID = "gridbreaker";
    private static final String LANDING_ID = "gridbreaker_landing";   // extra landing friction
    private static final int BRAKE_TICKS = 4;
    private static final int SETTLE_MAX_TICKS = 6;      // max wait to stop after landing
    private static final double SETTLED_STEP = 0.3;     // sideways speed counted as stopped
    private static final double LAND_RADIUS = 2.5;      // counts as reaching the dive target

    /** Open blocks needed above the head to start or chain a dash. */
    static final int HEADROOM = 4;

    private static final double WAVE_RADIUS = 7.0;      // outer ring: damage only
    private static final double CHAIN_RADIUS = 5.75;    // inner ring: hits in here chain
    private static final int WAVE_GROW_FRAMES = 9;
    private static final int WAVE_FRAMES = 15;  // frames after WAVE_GROW_FRAMES fade out
    private static final int WAVE_SPEED = 2;    // full radius in 5 ticks
    private static final float WAVE_SPRITE_SIZE = 16f;
    private static final double WAVE_DAMAGE = 4.0;   // 2 hearts, true damage
    /** Minimum ticks between one caster's wave hits on a target. */
    private static final int WAVE_HIT_GAP = 20;

    /** Height of each dash in a chain. */
    private static final double[] CHAIN_HEIGHT = {1.0, 1.35, 1.7};

    private final JavaPlugin plugin;
    private final DeathMessages deaths;
    private final String deathKey;
    private final Set<Display> displays = new HashSet<>();
    private final Set<UUID> fallSafe = new HashSet<>();
    private final Set<UUID> dashing = new HashSet<>();
    /** Last wave hit tick per caster and target. */
    private final Map<WaveHit, Integer> lastWaveHit = new HashMap<>();
    private final ItemStack[] frames = new ItemStack[FRAMES];
    private final ItemStack[] waveFrames = new ItemStack[WAVE_FRAMES];

    private record WaveHit(UUID caster, UUID target) {
    }

    public GridEffects(JavaPlugin plugin, DeathMessages deaths, String deathKey) {
        this.plugin = plugin;
        this.deaths = deaths;
        this.deathKey = deathKey;
        for (int i = 0; i < FRAMES; i++) {
            frames[i] = sprite("grid_ring_" + i);
        }
        for (int i = 0; i < WAVE_FRAMES; i++) {
            waveFrames[i] = sprite("grid_wave_" + i);
        }
    }

    private ItemStack sprite(String model) {
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(new NamespacedKey(plugin, model));
        stack.setItemMeta(meta);
        return stack;
    }

    /** Hop, hang, launch, shockwave on landing. */
    public void dash(Player owner) {
        dash(owner, 1);
    }

    /** True from the hop until landing or cancel. */
    public boolean isDashing(Player player) {
        return dashing.contains(player.getUniqueId());
    }

    /** Records a hit unless this target was hit too recently. */
    private boolean claimWaveHit(UUID caster, UUID target) {
        int now = Bukkit.getCurrentTick();
        lastWaveHit.values().removeIf(tick -> now - tick >= WAVE_HIT_GAP);
        return lastWaveHit.putIfAbsent(new WaveHit(caster, target), now) == null;
    }

    /** Runs dash {@code number} of a chain. */
    private void dash(Player owner, int number) {
        UUID id = owner.getUniqueId();
        if (!dashing.add(id)) return; // one dash at a time

        double height = CHAIN_HEIGHT[number - 1];
        World world = owner.getWorld();
        Vector forward = owner.getLocation().getDirection().setY(0);
        if (forward.lengthSquared() > 0.001) forward.normalize();
        else forward = new Vector();

        fallSafe.add(id);
        Glide.stop(plugin, owner, LANDING_ID); // restore normal friction for the chained hop
        owner.setVelocity(forward.multiply(HOP_FORWARD).setY(HOP_UP * height));
        ring(owner.getLocation().add(0, 0.2, 0), flat(), DASH_RING_SIZE * 1.5f, 2);
        world.playSound(owner.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_1, SoundCategory.PLAYERS, 1f, 1.3f);

        new BukkitRunnable() {
            int tick;
            Vector aim;
            Quaternionf facing;
            Location last;
            boolean gliding;
            Location target;    // dive target, null if level or upward
            int flightTicks = LAUNCH_TICKS;
            int touchdown;      // first ground contact tick, 0 until then
            Location previous;  // last tick's position after touchdown

            @Override
            public void run() {
                tick++;
                if (!owner.isOnline() || owner.isDead() || owner.getWorld() != world || tick > DASH_TIMEOUT
                        || owner.isInsideVehicle() || AbilityZone.contains(owner)) {
                    Glide.stop(plugin, owner, GLIDE_ID);
                    Glide.stop(plugin, owner, LANDING_ID);
                    fallSafe.remove(id);
                    dashing.remove(id);
                    cancel();
                    return;
                }
                owner.setFallDistance(0f);

                if (touchdown > 0) {
                    settle();
                    return;
                }
                if (tick < HANG_START) return;
                if (tick < LAUNCH_TICK) {
                    if (tick == HANG_START) Glide.hover(plugin, owner, GLIDE_ID);
                    hang(owner, tick);
                    return;
                }
                if (tick == LAUNCH_TICK) {
                    aim = launchDirection(owner, (float) (LAUNCH_MIN_PITCH * height));
                    // turn the ring to face the launch
                    facing = new Quaternionf().rotationTo(new Vector3f(0, 0, 1), aim.toVector3f());
                    target = diveTarget(owner, LAUNCH_SPEED * LAUNCH_TICKS);
                    if (target != null) {
                        // aim from the feet or they land short
                        Vector path = target.toVector().subtract(owner.getLocation().toVector());
                        aim = path.clone().normalize();
                        facing = new Quaternionf().rotationTo(new Vector3f(0, 0, 1), aim.toVector3f());
                        flightTicks = Math.min(LAUNCH_TICKS, (int) Math.ceil(path.length() / LAUNCH_SPEED) + 1);
                    }
                    last = chest(owner);
                    burst(last, facing);
                    Glide.launch(plugin, owner, GLIDE_ID, aim.clone().multiply(LAUNCH_SPEED));
                    // client-side stop on touchdown
                    Glide.restoreFriction(plugin, owner, GLIDE_ID);
                    if (target != null) {
                        Glide.keepGrounded(plugin, owner, GLIDE_ID);
                        Glide.stickyGround(plugin, owner, LANDING_ID);
                    }
                    gliding = true;
                }

                Location now = chest(owner);
                trail(last, now, facing);
                last = now;

                // while gliding, only reaching the target counts
                boolean canLand = !gliding || (target != null && near(owner, target));
                if (tick > LAUNCH_TICK && canLand && landed(owner)) {
                    Glide.stop(plugin, owner, GLIDE_ID);
                    dashing.remove(id);
                    brake(owner);
                    touchdown = tick;
                    previous = owner.getLocation();
                    return;
                }
                // launch ends on time, wall or ceiling;
                // dives ignore blocks since they aim into one
                if (gliding && (tick >= LAUNCH_TICK + flightTicks
                        || (target == null && tick > LAUNCH_TICK + 2 && blocked(owner, aim)))) {
                    Glide.stop(plugin, owner, GLIDE_ID);
                    Glide.stickyGround(plugin, owner, LANDING_ID); // no slide on landing
                    gliding = false;
                }
            }

            /** Shockwaves once the caster has stopped, so it's centred. */
            private void settle() {
                Location at = owner.getLocation();
                double dx = at.getX() - previous.getX();
                double dz = at.getZ() - previous.getZ();
                previous = at;
                boolean still = (owner.isOnGround() || owner.isInWater())
                        && dx * dx + dz * dz < SETTLED_STEP * SETTLED_STEP;
                if (!still && tick - touchdown < SETTLE_MAX_TICKS) return;

                shockwave(owner, number);
                // landing can be late; chained dashes keep protection
                later(5, () -> {
                    if (!dashing.contains(id)) fallSafe.remove(id);
                });
                cancel();
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Kills leftover momentum for a few ticks unless a new dash starts. */
    private void brake(Player owner) {
        new BukkitRunnable() {
            int tick;

            @Override
            public void run() {
                if (++tick > BRAKE_TICKS || !owner.isOnline() || owner.isDead() || dashing.contains(owner.getUniqueId())) {
                    // new dash handles friction
                    if (!dashing.contains(owner.getUniqueId())) Glide.stop(plugin, owner, LANDING_ID);
                    cancel();
                    return;
                }
                owner.setVelocity(new Vector(0, -0.5, 0)); // straight down, no slide or float
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    public boolean isFallSafe(Player player) {
        return fallSafe.contains(player.getUniqueId());
    }

    /** Holds the caster mid-air with sparks. */
    private void hang(Player owner, int tick) {
        World world = owner.getWorld();
        Location centre = chest(owner);
        if (tick == HANG_START) {
            world.playSound(centre, Sound.BLOCK_BEACON_POWER_SELECT, SoundCategory.PLAYERS, 1f, 2f);
        }
        if (tick % 3 == 0) ring(centre, flat(), DASH_RING_SIZE, 1);
    }

    private void burst(Location at, Quaternionf facing) {
        World world = at.getWorld();
        ring(at, facing, DASH_RING_SIZE * 2f, 2);
        world.spawnParticle(Particle.FLASH, at, 1, Color.fromRGB(Gridbreaker.COLOR.value()));
        world.playSound(at, Sound.ITEM_TRIDENT_RIPTIDE_3, SoundCategory.PLAYERS, 1f, 1.3f);
        world.playSound(at, Sound.ITEM_TRIDENT_THUNDER, SoundCategory.PLAYERS, 0.6f, 1.8f);
    }

    private static Vector launchDirection(Player owner, float minPitch) {
        Location eye = owner.getEyeLocation();
        eye.setPitch(Math.max(eye.getPitch(), minPitch));
        return eye.getDirection();
    }

    private static Location chest(Player player) {
        return player.getLocation().add(0, 1, 0);
    }

    private static boolean landed(Player owner) {
        return owner.isOnGround() || owner.isInWater() || owner.getWorld().rayTraceBlocks(owner.getLocation(),
                new Vector(0, -1, 0), 0.6, FluidCollisionMode.NEVER, true) != null;
    }

    /** Top of the targeted block if in range, else null. */
    private static Location diveTarget(Player owner, double range) {
        Location eye = owner.getEyeLocation();
        RayTraceResult hit = owner.getWorld().rayTraceBlocks(eye, eye.getDirection(), range,
                FluidCollisionMode.NEVER, true);
        if (hit == null || hit.getHitBlockFace() != BlockFace.UP
                || hit.getHitPosition().getY() >= owner.getLocation().getY()) return null;
        return hit.getHitPosition().toLocation(owner.getWorld());
    }

    private static boolean near(Player owner, Location target) {
        Location at = owner.getLocation();
        double dx = at.getX() - target.getX();
        double dz = at.getZ() - target.getZ();
        return dx * dx + dz * dz <= LAND_RADIUS * LAND_RADIUS;
    }

    private static boolean blocked(Player owner, Vector aim) {
        return owner.getWorld().rayTraceBlocks(chest(owner), aim, 1.2, FluidCollisionMode.NEVER, true) != null;
    }

    /** Ring over the last stretch. */
    private void trail(Location from, Location to, Quaternionf facing) {
        double length = from.distance(to);
        // that long means a teleport
        if (length < 0.3 || length > LAUNCH_SPEED * 4) return;
        ring(to, facing, DASH_RING_SIZE, 1);
    }

    private static Quaternionf flat() {
        return new Quaternionf().rotationX((float) (Math.PI / 2));
    }

    private void shockwave(Player owner, int number) {
        World world = owner.getWorld();
        Location centre = owner.getLocation().add(0, 0.15, 0);
        Quaternionf flat = new Quaternionf().rotationX((float) (Math.PI / 2));
        // 64px over 16 blocks keeps pixel size constant
        // nudge the half-pixel off-centre art
        ItemDisplay display = spawn(centre.clone().add(0.125, 0, 0.125), flat, WAVE_SPRITE_SIZE);
        display.setItemStack(waveFrames[0]);
        Set<UUID> hit = new HashSet<>();
        world.playSound(centre, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, SoundCategory.PLAYERS, 1f, 0.8f);

        new BukkitRunnable() {
            int frame;
            boolean chained;

            @Override
            public void run() {
                if (!owner.isOnline() || frame >= WAVE_FRAMES || !display.isValid()) {
                    remove(display);
                    cancel();
                    return;
                }
                boolean growing = frame < WAVE_GROW_FRAMES;
                // skip growth, then fade
                frame = growing ? Math.min(frame + WAVE_SPEED, WAVE_GROW_FRAMES) : frame + 1;
                display.setItemStack(waveFrames[frame - 1]);
                if (!growing) return;
                double radius = WAVE_RADIUS * frame / WAVE_GROW_FRAMES;
                heave(centre, radius);

                for (LivingEntity target : world.getNearbyLivingEntities(centre, radius, 2.5, radius)) {
                    Vector away = target.getLocation().toVector().subtract(centre.toVector()).setY(0);
                    if (away.lengthSquared() > radius * radius) continue;
                    if (!Targets.canTarget(owner, target) || !hit.add(target.getUniqueId())) continue;
                    if (!claimWaveHit(owner.getUniqueId(), target.getUniqueId())) continue;

                    deaths.mark(target, owner, deathKey);
                    if (!TrueDamage.of(WAVE_DAMAGE).attacker(owner).type(DamageType.LIGHTNING_BOLT).apply(target)) continue;
                    // measured before away is turned into knockback
                    boolean inner = away.lengthSquared() <= CHAIN_RADIUS * CHAIN_RADIUS;
                    if (away.lengthSquared() > 0.01) away.normalize().multiply(1.1);
                    target.setVelocity(away.setY(0.55));

                    // an inner ring hit on a player or dummy chains a higher dash, once per wave
                    if (!chained && inner && number < CHAIN_HEIGHT.length
                            && (target instanceof Player || target instanceof Mannequin)
                            && !owner.isDead() && !owner.isInsideVehicle() && !owner.isGliding()
                            && !AbilityZone.contains(owner) && Headroom.has(owner, HEADROOM)) {
                        chained = true;
                        dash(owner, number + 1);
                    }
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Lifts ground blocks as the wave passes. */
    private void heave(Location centre, double radius) {
        World world = centre.getWorld();
        Set<Block> done = new HashSet<>();
        List<BlockDisplay> tiles = new ArrayList<>();
        List<Float> heights = new ArrayList<>();
        int points = (int) Math.ceil(radius * 4);
        for (int i = 0; i < points; i++) {
            double angle = Math.PI * 2 * i / points;
            Block ground = surface(centre.clone().add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius));
            if (ground == null || !done.add(ground)) continue;

            Block above = ground.getRelative(BlockFace.UP);
            BlockDisplay tile = world.spawn(ground.getLocation(), BlockDisplay.class, d -> {
                d.setPersistent(false);
                d.setBlock(ground.getBlockData());
                // use light from above, or it renders black
                d.setBrightness(new Display.Brightness(above.getLightFromBlocks(), above.getLightFromSky()));
                d.setTransformation(lifted(0));
            });
            displays.add(tile);
            tiles.add(tile);
            heights.add(0.25f + ThreadLocalRandom.current().nextFloat() * 0.25f);
            if (i % 3 == 0) {
                world.spawnParticle(Particle.BLOCK, above.getLocation().add(0.5, 0.1, 0.5),
                        4, 0.25, 0.05, 0.25, ground.getBlockData());
            }
        }
        if (!tiles.isEmpty()) animate(tiles, heights);
    }

    /** Raises and removes a ring of tiles with one task. */
    private void animate(List<BlockDisplay> tiles, List<Float> heights) {
        new BukkitRunnable() {
            int tick;

            @Override
            public void run() {
                tick++;
                // delay so the client sees the start position
                if (tick == 2) {
                    for (int i = 0; i < tiles.size(); i++) lift(tiles.get(i), heights.get(i), 2);
                } else if (tick == 5) {
                    tiles.forEach(tile -> lift(tile, 0, 4));
                } else if (tick >= 10) {
                    tiles.forEach(GridEffects.this::remove);
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Solid block with air above near the feet, or null. */
    private static Block surface(Location at) {
        for (int dy = 0; dy >= -2; dy--) {
            Block block = at.getBlock().getRelative(0, dy, 0);
            if (block.getType().isOccluding() && block.getRelative(BlockFace.UP).isPassable()) return block;
        }
        return null;
    }

    private static void lift(BlockDisplay tile, float height, int ticks) {
        tile.setInterpolationDelay(0);
        tile.setInterpolationDuration(ticks);
        tile.setTransformation(lifted(height));
    }

    private static Transformation lifted(float height) {
        return new Transformation(new Vector3f(0, height, 0), new Quaternionf(),
                new Vector3f(1, 1, 1), new Quaternionf());
    }

    private void later(long ticks, Runnable task) {
        plugin.getServer().getScheduler().runTaskLater(plugin, task, ticks);
    }

    /** Plays each ring frame once, then removes it. */
    private void ring(Location at, Quaternionf rotation, float size, long period) {
        ItemDisplay display = spawn(at, rotation, size);
        new BukkitRunnable() {
            int frame;

            @Override
            public void run() {
                if (++frame >= FRAMES || !display.isValid()) {
                    remove(display);
                    cancel();
                    return;
                }
                display.setItemStack(frames[frame]);
            }
        }.runTaskTimer(plugin, period, period);
    }

    private ItemDisplay spawn(Location at, Quaternionf rotation, float size) {
        // rotation comes only from the transformation
        Location location = new Location(at.getWorld(), at.getX(), at.getY(), at.getZ());
        ItemDisplay display = at.getWorld().spawn(location, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemStack(frames[0]);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setInterpolationDuration(1);
            d.setTransformation(transform(rotation, size));
        });
        displays.add(display);
        return display;
    }

    private static Transformation transform(Quaternionf rotation, float size) {
        return new Transformation(new Vector3f(), new Quaternionf(rotation),
                new Vector3f(size, size, 0.05f), new Quaternionf());
    }

    private void remove(Display display) {
        displays.remove(display);
        display.remove();
    }

    public void removeAll() {
        displays.forEach(Display::remove);
        displays.clear();
    }
}
