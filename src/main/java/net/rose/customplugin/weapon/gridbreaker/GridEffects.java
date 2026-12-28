package net.rose.customplugin.weapon.gridbreaker;

import net.rose.customplugin.api.damage.DeathMessages;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.motion.Glide;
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

/** The Gridbreaker's overdrive dash and shockwave, drawn with the animated ring from the resource pack. */
public final class GridEffects {

    private static final int FRAMES = 9;

    private static final double HOP_FORWARD = 0.9;
    private static final double HOP_UP = 0.85;
    private static final int HANG_START = 7;            // ticks: the hop ends and the caster stops in the air
    private static final int LAUNCH_TICK = 18;
    private static final double LAUNCH_SPEED = 2.0;     // blocks per tick
    private static final int LAUNCH_TICKS = 12;         // up to about 24 blocks
    private static final float LAUNCH_MIN_PITCH = -45;  // how steeply the launch can aim up (negative is up)
    private static final float DASH_RING_SIZE = 2.6f;
    private static final int DASH_TIMEOUT = 120;
    private static final String GLIDE_ID = "gridbreaker";
    private static final String LANDING_ID = "gridbreaker_landing";   // extra ground friction, outlasts the glide
    private static final int BRAKE_TICKS = 4;
    private static final int SETTLE_MAX_TICKS = 6;      // longest wait after touchdown for the caster to stop
    private static final double SETTLED_STEP = 0.3;     // moving less than this per tick sideways counts as stopped
    private static final double LAND_RADIUS = 2.5;      // how close to the aimed spot a dive counts as arrived

    private static final double WAVE_RADIUS = 7.0;
    private static final int WAVE_GROW_FRAMES = 9;
    private static final int WAVE_FRAMES = 15;  // the frames after WAVE_GROW_FRAMES are the fade out
    private static final int WAVE_SPEED = 2;    // growth frames per tick: full radius in 5 ticks
    private static final float WAVE_SPRITE_SIZE = 16f;
    private static final double WAVE_DAMAGE = 4.0;   // 2 hearts, true damage
    /** One caster's waves can't hurt the same target again within this many ticks, so waves never stack. */
    private static final int WAVE_HIT_GAP = 20;

    /** How big the first, second and third dash of a chain are: each one goes less high and less far. */
    private static final double[] CHAIN_POWER = {1.0, 0.85, 0.7};

    private final JavaPlugin plugin;
    private final DeathMessages deaths;
    private final String deathKey;
    private final Set<Display> displays = new HashSet<>();
    private final Set<UUID> fallSafe = new HashSet<>();
    private final Set<UUID> dashing = new HashSet<>();
    /** Game tick of the last shockwave hit, per caster and target. */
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

    /** Hops forward, hangs in the air, launches where the caster is looking and shockwaves where they land. */
    public void dash(Player owner) {
        dash(owner, 1);
    }

    /** True while a dash is in progress: from the hop until it lands or is called off. */
    public boolean isDashing(Player player) {
        return dashing.contains(player.getUniqueId());
    }

    /** False if this caster's waves hit the target too recently; otherwise records this hit. */
    private boolean claimWaveHit(UUID caster, UUID target) {
        int now = Bukkit.getCurrentTick();
        lastWaveHit.values().removeIf(tick -> now - tick >= WAVE_HIT_GAP);
        return lastWaveHit.putIfAbsent(new WaveHit(caster, target), now) == null;
    }

    /** Dash number {@code number} of the chain. */
    private void dash(Player owner, int number) {
        UUID id = owner.getUniqueId();
        if (!dashing.add(id)) return; // never two dashes at once: each would end in its own shockwave

        double power = CHAIN_POWER[number - 1];
        int launchTicks = (int) Math.round(LAUNCH_TICKS * power);
        World world = owner.getWorld();
        Vector forward = owner.getLocation().getDirection().setY(0);
        if (forward.lengthSquared() > 0.001) forward.normalize();
        else forward = new Vector();

        fallSafe.add(id);
        Glide.stop(plugin, owner, LANDING_ID); // a chained dash hops off the ground: it needs normal friction
        owner.setVelocity(forward.multiply(HOP_FORWARD * power).setY(HOP_UP * power));
        ring(owner.getLocation().add(0, 0.2, 0), flat(), DASH_RING_SIZE * 1.5f, 2);
        world.playSound(owner.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_1, SoundCategory.PLAYERS, 1f, 1.3f);

        new BukkitRunnable() {
            int tick;
            Vector aim;
            Quaternionf facing;
            Location last;
            boolean gliding;
            Location target;    // the spot being dived at, or null for a level or upward launch
            int flightTicks = launchTicks;
            int touchdown;      // the tick they first reached the ground, 0 until then
            Location previous;  // where they were on the tick before, after touchdown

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
                    aim = launchDirection(owner, (float) (LAUNCH_MIN_PITCH * power));
                    // The ring sprite lies in the XY plane: turn it to face along the launch.
                    facing = new Quaternionf().rotationTo(new Vector3f(0, 0, 1), aim.toVector3f());
                    target = diveTarget(owner, LAUNCH_SPEED * launchTicks);
                    if (target != null) {
                        // Aim from the feet, not parallel to the eyes, or they land short of the crosshair.
                        Vector path = target.toVector().subtract(owner.getLocation().toVector());
                        aim = path.clone().normalize();
                        facing = new Quaternionf().rotationTo(new Vector3f(0, 0, 1), aim.toVector3f());
                        flightTicks = Math.min(launchTicks, (int) Math.ceil(path.length() / LAUNCH_SPEED) + 1);
                    }
                    last = chest(owner);
                    burst(last, facing);
                    Glide.launch(plugin, owner, GLIDE_ID, aim.clone().multiply(LAUNCH_SPEED));
                    // Let their client stop them on touchdown, without waiting for the server.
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

                // While gliding, only arriving at the aimed spot counts: skimming other ground doesn't end the dash.
                boolean canLand = !gliding || (target != null && near(owner, target));
                if (tick > LAUNCH_TICK && canLand && landed(owner)) {
                    Glide.stop(plugin, owner, GLIDE_ID);
                    dashing.remove(id);
                    brake(owner);
                    touchdown = tick;
                    previous = owner.getLocation();
                    return;
                }
                // The launch ends after its time, or on a wall or ceiling, and the caster drops from there.
                // A dive runs into its own target, so only level and upward launches stop early for blocks.
                if (gliding && (tick >= LAUNCH_TICK + flightTicks
                        || (target == null && tick > LAUNCH_TICK + 2 && blocked(owner, aim)))) {
                    Glide.stop(plugin, owner, GLIDE_ID);
                    Glide.stickyGround(plugin, owner, LANDING_ID); // no slide when the drop ends
                    gliding = false;
                }
            }

            /** Releases the shockwave once the caster has come to rest, so it is centred under them. */
            private void settle() {
                Location at = owner.getLocation();
                double dx = at.getX() - previous.getX();
                double dz = at.getZ() - previous.getZ();
                previous = at;
                boolean still = (owner.isOnGround() || owner.isInWater())
                        && dx * dx + dz * dz < SETTLED_STEP * SETTLED_STEP;
                if (!still && tick - touchdown < SETTLE_MAX_TICKS) return;

                shockwave(owner, number);
                // The landing itself can arrive a few ticks late. The next dash of a chain keeps the protection.
                later(5, () -> {
                    if (!dashing.contains(id)) fallSafe.remove(id);
                });
                cancel();
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Kills the momentum left from the launch for a few ticks after landing, unless the next dash has started. */
    private void brake(Player owner) {
        new BukkitRunnable() {
            int tick;

            @Override
            public void run() {
                if (++tick > BRAKE_TICKS || !owner.isOnline() || owner.isDead() || dashing.contains(owner.getUniqueId())) {
                    // A new dash manages the friction itself.
                    if (!dashing.contains(owner.getUniqueId())) Glide.stop(plugin, owner, LANDING_ID);
                    cancel();
                    return;
                }
                owner.setVelocity(new Vector(0, -0.5, 0)); // straight down: no slide, no floating
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    public boolean isFallSafe(Player player) {
        return fallSafe.contains(player.getUniqueId());
    }

    /** Holds the caster still in the air while sparks gather around them. */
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

    /** The top of the block the caster is looking down at, if the launch can reach it, or null. */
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

    /** A ring on the stretch just covered. */
    private void trail(Location from, Location to, Quaternionf facing) {
        double length = from.distance(to);
        // Anything this long was a teleport, not the launch.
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
        // 64 pixels over 16 blocks: every frame keeps the same pixel size, the drawing is what grows.
        // The art is centred on pixel (32, 32), half a pixel past the sprite's middle: nudge it back.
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
                // Skip through the growth, then fade out at one frame per tick.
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
                    if (away.lengthSquared() > 0.01) away.normalize().multiply(1.1);
                    target.setVelocity(away.setY(0.55));

                    // Hitting a player (or a test dummy) starts the next, smaller dash, once per wave.
                    if (!chained && number < CHAIN_POWER.length
                            && (target instanceof Player || target instanceof Mannequin)
                            && !owner.isDead() && !owner.isInsideVehicle() && !owner.isGliding()
                            && !AbilityZone.contains(owner)) {
                        chained = true;
                        dash(owner, number + 1);
                    }
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Kicks up a circle of the actual ground blocks as the wave passes under them. */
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
                // Lit like the air above it, otherwise a block inside the ground renders black.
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

    /** Raises, drops and removes one ring of tiles with a single task. */
    private void animate(List<BlockDisplay> tiles, List<Float> heights) {
        new BukkitRunnable() {
            int tick;

            @Override
            public void run() {
                tick++;
                // Two ticks, so the client has the tile at rest before it is told to move it.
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

    /** The solid block with open space above it, within a block of the caster's feet, or null. */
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

    /** A ring that plays through every frame once, {@code period} ticks each, then disappears. */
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
        // No yaw or pitch: the transformation alone decides which way the ring faces.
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
