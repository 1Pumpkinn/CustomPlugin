package net.rose.customPlugin.weapon.gridbreaker;

import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Targets;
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
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** The Gridbreaker's skyfall and shockwave, drawn with the animated ring from the resource pack. */
public final class GridEffects {

    private static final int FRAMES = 9;

    private static final double DIVE_LAUNCH = 1.3;
    private static final double DIVE_SLAM = -2.5;
    private static final int DIVE_HANG_TICK = 12;   // the slam starts here
    private static final int DIVE_TIMEOUT = 80;
    private static final double DIVE_RADIUS = 4.0;
    private static final double DIVE_DAMAGE = 6.0;  // 3 hearts, true damage
    private static final float DIVE_RING_SIZE = 2.6f;

    private static final double WAVE_RADIUS = 7.0;
    private static final int WAVE_TICKS = 9;
    private static final int WAVE_FRAMES = 15;  // the frames after WAVE_TICKS are the fade out
    private static final float WAVE_SPRITE_SIZE = 16f;
    private static final double WAVE_DAMAGE = 4.0;   // 2 hearts, true damage

    private static final float AXE_SIZE = 1.6f;
    private static final float READY_ANGLE = 35f;
    private static final float RAISED_ANGLE = 0f;
    private static final float SLAMMED_ANGLE = 125f;
    private static final int WINDUP_END = 8;
    private static final int HOLD_END = 10;
    private static final int SWING_END = 15;
    private static final int END_TICK = 28;

    private final JavaPlugin plugin;
    private final DeathMessages deaths;
    private final String deathKey;
    private final Set<Display> displays = new HashSet<>();
    private final Set<UUID> diving = new HashSet<>();
    private final ItemStack[] frames = new ItemStack[FRAMES];
    private final ItemStack[] waveFrames = new ItemStack[WAVE_FRAMES];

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

    /** Launches the caster up, then slams them down, leaving rings hanging along the way. */
    public void dive(Player owner) {
        World world = owner.getWorld();
        UUID id = owner.getUniqueId();
        diving.add(id);
        owner.setVelocity(owner.getVelocity().setY(DIVE_LAUNCH));
        ring(owner.getLocation().add(0, 0.2, 0), flat(), DIVE_RING_SIZE * 1.5f, 2);
        world.playSound(owner.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_3, SoundCategory.PLAYERS, 1f, 1.2f);

        new BukkitRunnable() {
            int tick;

            @Override
            public void run() {
                tick++;
                if (!owner.isOnline() || owner.isDead() || owner.getWorld() != world || tick > DIVE_TIMEOUT) {
                    diving.remove(id);
                    cancel();
                    return;
                }
                owner.setFallDistance(0f);

                if (tick > DIVE_HANG_TICK + 1 && (owner.isInWater() || world.rayTraceBlocks(owner.getLocation(),
                        new Vector(0, -1, 0), 0.6, FluidCollisionMode.NEVER, true) != null)) {
                    impact(owner);
                    later(5, () -> diving.remove(id)); // the landing itself can arrive a few ticks late
                    cancel();
                    return;
                }

                if (tick >= DIVE_HANG_TICK) {
                    owner.setVelocity(new Vector(0, DIVE_SLAM, 0));
                    if (tick == DIVE_HANG_TICK) {
                        world.playSound(owner.getLocation(), Sound.ITEM_TRIDENT_THUNDER, SoundCategory.PLAYERS, 0.5f, 1.8f);
                    }
                }
                if (tick % 2 == 0) {
                    Location at = owner.getLocation();
                    ring(at, flat(), DIVE_RING_SIZE, 2);
                    world.spawnParticle(Particle.ELECTRIC_SPARK, at, 8, 0.4, 0.2, 0.4, 0.05);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    public boolean isDiving(Player player) {
        return diving.contains(player.getUniqueId());
    }

    private void impact(Player owner) {
        World world = owner.getWorld();
        Location centre = owner.getLocation().add(0, 0.2, 0);
        world.playSound(centre, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.PLAYERS, 1f, 1.4f);
        world.spawnParticle(Particle.ELECTRIC_SPARK, centre, 60, 1.5, 0.3, 1.5, 0.4);
        // Three rings bursting one after another, narrowing as they climb.
        for (int i = 0; i < 3; i++) {
            Location at = centre.clone().add(0, i * 1.4, 0);
            float size = (float) (DIVE_RADIUS * 2 * 16 / 12) * (1f - i * 0.25f);
            later(i * 3L, () -> ring(at, flat(), size, 2));
        }

        for (LivingEntity target : world.getNearbyLivingEntities(centre, DIVE_RADIUS, 2.5, DIVE_RADIUS)) {
            if (!Targets.canTarget(owner, target)) continue;
            deaths.mark(target, owner, deathKey);
            if (TrueDamage.of(DIVE_DAMAGE).attacker(owner).type(DamageType.LIGHTNING_BOLT).apply(target)) {
                target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1));
            }
        }
    }

    private static Quaternionf flat() {
        return new Quaternionf().rotationX((float) (Math.PI / 2));
    }

    /** The axe is raised overhead and slammed down; the shockwave fires on impact. */
    public void slam(Player owner) {
        World world = owner.getWorld();
        float yaw = owner.getLocation().getYaw();
        ItemStack axe = owner.getInventory().getItemInMainHand().clone();
        Location start = owner.getLocation();
        start.setPitch(0);
        ItemDisplay display = world.spawn(start, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemStack(axe);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setTransformation(swing(READY_ANGLE, AXE_SIZE));
        });
        displays.add(display);
        // Riding the player lets the client move the axe with them every frame, with no teleport stutter.
        owner.addPassenger(display);
        display.setRotation(yaw, 0);
        world.playSound(start, Sound.ITEM_TRIDENT_RETURN, SoundCategory.PLAYERS, 1f, 0.6f);

        new BukkitRunnable() {
            int tick;

            @Override
            public void run() {
                tick++;
                if (!owner.isOnline() || owner.isDead() || owner.getWorld() != world || !display.isValid()
                        || tick > END_TICK) {
                    remove(display);
                    cancel();
                    return;
                }

                if (tick <= WINDUP_END) {
                    // Eases in and out as it lifts overhead.
                    float t = (float) tick / WINDUP_END;
                    pose(display, lerp(READY_ANGLE, RAISED_ANGLE, t * t * (3 - 2 * t)), AXE_SIZE, 2);
                } else if (tick > HOLD_END && tick <= SWING_END) {
                    // Accelerates all the way down.
                    float t = (float) (tick - HOLD_END) / (SWING_END - HOLD_END);
                    pose(display, lerp(RAISED_ANGLE, SLAMMED_ANGLE, t * t), AXE_SIZE, 2);
                } else if (tick == SWING_END + 1) {
                    shockwave(owner);
                    pose(display, SLAMMED_ANGLE - 12, AXE_SIZE, 2); // small bounce off the ground
                } else if (tick == SWING_END + 3) {
                    pose(display, SLAMMED_ANGLE, AXE_SIZE, 2);
                } else if (tick == END_TICK - 4) {
                    pose(display, SLAMMED_ANGLE, 0.01f, 4); // shrinks away instead of popping
                }
            }
        }.runTaskTimer(plugin, 2L, 1L); // the client needs the first pose before it can animate from it
    }

    private static float lerp(float from, float to, float t) {
        return from + (to - from) * t;
    }

    private static void pose(ItemDisplay display, float degrees, float size, int ticks) {
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(ticks);
        display.setTransformation(swing(degrees, size));
    }

    /** The axe tipped forward by {@code degrees} from upright, turning around its grip. */
    private static Transformation swing(float degrees, float size) {
        Quaternionf rotation = new Quaternionf().rotationX((float) Math.toRadians(degrees));
        // The display turns around the model's middle, so shift it to keep the grip (11 pixels lower) in place.
        // It rides on top of the player, so the grip sits 0.4 blocks below that.
        Vector3f offset = rotation.transform(new Vector3f(0, 11f / 16 * size, 0)).add(0, -0.4f, 0.5f);
        return new Transformation(offset, rotation, new Vector3f(size, size, size), new Quaternionf());
    }

    private void shockwave(Player owner) {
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
            int tick;

            @Override
            public void run() {
                if (!owner.isOnline() || tick >= WAVE_FRAMES || !display.isValid()) {
                    remove(display);
                    cancel();
                    return;
                }
                tick++;
                display.setItemStack(waveFrames[tick - 1]);
                if (tick > WAVE_TICKS) return;
                double radius = WAVE_RADIUS * tick / WAVE_TICKS;
                if (tick % 2 == 0) heave(centre, radius);

                for (LivingEntity target : world.getNearbyLivingEntities(centre, radius, 2.5, radius)) {
                    Vector away = target.getLocation().toVector().subtract(centre.toVector()).setY(0);
                    if (away.lengthSquared() > radius * radius) continue;
                    if (!Targets.canTarget(owner, target) || !hit.add(target.getUniqueId())) continue;

                    deaths.mark(target, owner, deathKey);
                    if (!TrueDamage.of(WAVE_DAMAGE).attacker(owner).type(DamageType.LIGHTNING_BOLT).apply(target)) continue;
                    if (away.lengthSquared() > 0.01) away.normalize().multiply(1.1);
                    target.setVelocity(away.setY(0.55));
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Kicks up a circle of the actual ground blocks as the wave passes under them. */
    private void heave(Location centre, double radius) {
        World world = centre.getWorld();
        Set<Block> done = new HashSet<>();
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
            float height = 0.25f + ThreadLocalRandom.current().nextFloat() * 0.25f;
            later(1, () -> lift(tile, height, 2));
            later(4, () -> lift(tile, 0, 4));
            later(9, () -> remove(tile));
            if (i % 3 == 0) {
                world.spawnParticle(Particle.BLOCK, above.getLocation().add(0.5, 0.1, 0.5),
                        4, 0.25, 0.05, 0.25, ground.getBlockData());
            }
        }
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
