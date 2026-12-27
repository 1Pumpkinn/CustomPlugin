package net.rose.customplugin.weapon.gravestonemace;

import net.rose.customplugin.api.damage.DeathMessages;
import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.feature.combat.CombatListener;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.NamespacedKey;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Shulker;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Gravestone Mace's first ability. The caster throws a gravestone: it flies in an arc and does nothing until it
 * touches the ground (players and mobs in its way don't stop it, and a wall just makes it drop). Where it lands it
 * gives every valid target Weakness and Wither and knocks them back (no impact damage); a moment later the stone itself rises and stays for
 * {@link #STAND_TICKS}. A stone that is still in the air after {@link #MAX_FLIGHT_TICKS} is removed and does nothing.
 *
 * <p>The stone is drawn with an item display (the gravestone model) and made solid with invisible, inert shulkers (a shulker's hitbox stops
 * players the way a boat does), so no block in the world is ever changed. Every entity is non persistent and is
 * removed when the stone expires or the plugin disables.
 */
public final class Gravestones {

    public static final int STAND_TICKS = 5 * 20;
    public static final int EFFECT_TICKS = 5 * 20;

    private static final double THROW_SPEED = 1.1;
    private static final double THROW_GRAVITY = 0.04;
    /** Longest a thrown stone may stay in the air (20 seconds) before it is removed without doing anything. */
    public static final int MAX_FLIGHT_TICKS = 20 * 20;
    private static final double TERMINAL_FALL_SPEED = 3.0;
    private static final double WALL_FRICTION = 0.5;
    private static final float THROWN_SCALE = 1.0f;
    private static final double IMPACT_RADIUS = 3.0;
    private static final double KNOCKBACK = 1.3;
    private static final double KNOCKBACK_LIFT = 0.45;
    private static final int RISE_DELAY_TICKS = 3;
    private static final float MODEL_SCALE = 2.2f;
    private static final float MODEL_CENTER_TO_FEET = 0.5f;
    private static final float MODEL_DEPTH_OFFSET = 1f / 16f;

    private static final BlockData RUBBLE = Material.DEEPSLATE.createBlockData();

    private final JavaPlugin plugin;
    private final DeathMessages deaths;
    private final String deathKey;
    private final Set<Stone> stones = new HashSet<>();
    private final Set<Flight> flights = new HashSet<>();
    private final ItemStack model;

    public Gravestones(JavaPlugin plugin, DeathMessages deaths, String deathKey) {
        this.plugin = plugin;
        this.model = new ItemStack(Material.STICK);
        ItemMeta meta = model.getItemMeta();
        meta.setItemModel(new NamespacedKey(plugin, "gravestone"));
        model.setItemMeta(meta);
        this.deaths = deaths;
        this.deathKey = deathKey;
    }

    /** Throws a gravestone from the caster's eyes along their look direction. */
    public void throwStone(Player owner) {
        Location eye = owner.getEyeLocation();
        owner.getWorld().playSound(eye, Sound.ENTITY_SNOWBALL_THROW, 1f, 0.5f);
        Flight flight = new Flight(owner, eye.clone().add(eye.getDirection().multiply(0.8)),
                eye.getDirection().multiply(THROW_SPEED));
        flights.add(flight);
        flight.start();
    }

    public void removeAll() {
        for (Flight flight : new ArrayList<>(flights)) flight.stop();
        for (Stone stone : new ArrayList<>(stones)) stone.remove();
    }

    /** The stone has landed at {@code impact}: settle it on the ground there, strike, and raise it shortly after. */
    private void land(Player owner, Location impact, Vector facingHint) {
        Location spot = groundBelow(impact);
        Vector facing = facingHint.clone().setY(0);
        if (facing.lengthSquared() < 1.0E-4) facing = owner.getLocation().getDirection().setY(0);
        if (facing.lengthSquared() < 1.0E-4) facing = new Vector(0, 0, 1);
        facing.normalize();
        spot.setYaw((float) Math.toDegrees(Math.atan2(-facing.getX(), facing.getZ())));
        spot.setPitch(0f);

        World world = spot.getWorld();
        world.playSound(spot, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 0.6f);
        world.spawnParticle(Particle.BLOCK, spot.clone().add(0, 0.3, 0), 50, 1.2, 0.2, 1.2, 0.1, RUBBLE);
        strike(owner, spot);

        plugin.getServer().getScheduler().runTaskLater(plugin, () -> raise(spot), RISE_DELAY_TICKS);
    }

    /** The first solid floor at or below {@code from} (within a few blocks), or {@code from} itself if there is none. */
    private Location groundBelow(Location from) {
        World world = from.getWorld();
        Location above = from.clone().add(0, 0.5, 0);
        RayTraceResult ground = world.rayTraceBlocks(above, new Vector(0, -1, 0), 6.0, FluidCollisionMode.NEVER, true);
        Location spot = from.clone();
        if (ground != null) spot.setY(ground.getHitPosition().getY());
        return spot;
    }

    private void strike(Player owner, Location spot) {
        World world = spot.getWorld();
        Location center = spot.clone().add(0, 1.0, 0);
        for (Entity entity : world.getNearbyEntities(center, IMPACT_RADIUS, IMPACT_RADIUS, IMPACT_RADIUS)) {
            if (!Targets.canTarget(owner, entity)) continue;
            LivingEntity target = (LivingEntity) entity;

            // No impact damage, so combat and the kill have to be claimed here. The server remembers a killer for
            // 100 ticks, which covers the Wither.
            if (target instanceof Player victim) CombatListener.hit(owner, victim);
            target.setKiller(owner);
            deaths.markWither(target, owner, deathKey, EFFECT_TICKS);
            target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, EFFECT_TICKS, 0));
            target.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, EFFECT_TICKS, 0));

            Vector away = target.getLocation().toVector().subtract(spot.toVector()).setY(0);
            if (away.lengthSquared() < 1.0E-4) away = owner.getLocation().getDirection().setY(0);
            if (away.lengthSquared() < 1.0E-4) away = new Vector(0, 0, 1);
            target.setVelocity(away.normalize().multiply(KNOCKBACK).setY(KNOCKBACK_LIFT));
        }
    }

    private void raise(Location spot) {
        World world = spot.getWorld();
        Stone stone = new Stone();

        Vector facing = new Vector(-Math.sin(Math.toRadians(spot.getYaw())), 0, Math.cos(Math.toRadians(spot.getYaw())));
        Vector right = new Vector(-facing.getZ(), 0, facing.getX());

        for (double side : new double[]{-0.5, 0.5}) {
            for (double height : new double[]{0.0, 1.0}) {
                Location at = spot.clone().add(right.clone().multiply(side)).add(0, height, 0);
                stone.parts.add(world.spawn(at, Shulker.class, shulker -> {
                    shulker.setAI(false);
                    shulker.setInvisible(true);
                    shulker.setInvulnerable(true);
                    shulker.setSilent(true);
                    shulker.setGravity(false);
                    shulker.setPersistent(false);
                    shulker.setPeek(0f);
                }));
            }
        }

        stone.parts.add(stoneDisplay(spot));

        world.playSound(spot, Sound.BLOCK_ANVIL_LAND, 0.8f, 0.5f);
        world.spawnParticle(Particle.BLOCK, spot.clone().add(0, 1.0, 0), 40, 0.8, 0.8, 0.3, 0.1, RUBBLE);

        stones.add(stone);
        stone.expiry = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            world.playSound(spot, Sound.BLOCK_DEEPSLATE_BREAK, 1f, 0.7f);
            world.spawnParticle(Particle.BLOCK, spot.clone().add(0, 1.0, 0), 40, 0.8, 0.8, 0.3, 0.1, RUBBLE);
            stone.remove();
        }, STAND_TICKS);
    }

    private ItemDisplay stoneDisplay(Location spot) {
        return spot.getWorld().spawn(spot, ItemDisplay.class, d -> {
            d.setItemStack(model);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setTransformation(new Transformation(
                    new Vector3f(0f, MODEL_CENTER_TO_FEET * MODEL_SCALE, -MODEL_DEPTH_OFFSET * MODEL_SCALE),
                    new AxisAngle4f(), new Vector3f(MODEL_SCALE, MODEL_SCALE, MODEL_SCALE), new AxisAngle4f()));
            d.setPersistent(false);
        });
    }

    /** A gravestone in the air: moves a display along an arc until it hits a block or a valid target. */
    private final class Flight {
        private final Player owner;
        private final Vector velocity;
        private Location position;
        private ItemDisplay display;
        private BukkitTask task;
        private int ticks;

        private Flight(Player owner, Location start, Vector velocity) {
            this.owner = owner;
            this.position = start;
            this.velocity = velocity;
        }

        private void start() {
            display = position.getWorld().spawn(position, ItemDisplay.class, d -> {
                d.setItemStack(model);
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                        new Vector3f(THROWN_SCALE, THROWN_SCALE, THROWN_SCALE), new AxisAngle4f()));
                d.setTeleportDuration(1);
                d.setPersistent(false);
            });
            task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
        }

        private void tick() {
            if (!owner.isOnline() || !display.isValid()) {
                stop();
                return;
            }
            World world = position.getWorld();
            // Out of time, or fell out of the world: it is simply gone, nothing happens.
            if (++ticks > MAX_FLIGHT_TICKS || position.getY() < world.getMinHeight() - 16) {
                world.spawnParticle(Particle.BLOCK, position, 20, 0.3, 0.3, 0.3, 0.1, RUBBLE);
                stop();
                return;
            }

            double length = velocity.length();
            Vector direction = velocity.clone().normalize();
            RayTraceResult hit = world.rayTraceBlocks(position, direction, length, FluidCollisionMode.NEVER, true);
            if (hit != null) {
                BlockFace face = hit.getHitBlockFace();
                Location at = hit.getHitPosition().toLocation(world);
                if (face == BlockFace.UP) {
                    finish(at); // touched the ground: now it activates
                    return;
                }
                // A wall or a ceiling only stops the stone going that way; it keeps falling.
                position = at;
                if (face != null) {
                    Vector normal = face.getDirection();
                    position.add(normal.clone().multiply(0.1));
                    if (normal.getX() != 0) velocity.setX(0);
                    if (normal.getZ() != 0) velocity.setZ(0);
                    if (normal.getY() != 0) velocity.setY(Math.min(0, velocity.getY()));
                    velocity.setX(velocity.getX() * WALL_FRICTION);
                    velocity.setZ(velocity.getZ() * WALL_FRICTION);
                }
            } else {
                position = position.clone().add(velocity);
            }

            velocity.setY(Math.max(-TERMINAL_FALL_SPEED, velocity.getY() - THROW_GRAVITY));
            display.teleport(position);
            world.spawnParticle(Particle.BLOCK, position, 3, 0.15, 0.15, 0.15, 0.0, RUBBLE);
        }

        private void finish(Location at) {
            Vector heading = velocity.clone();
            stop();
            land(owner, at, heading);
        }

        private void stop() {
            if (task != null) task.cancel();
            if (display != null && display.isValid()) display.remove();
            flights.remove(this);
        }
    }

    private final class Stone {
        private final List<Entity> parts = new ArrayList<>();
        private BukkitTask expiry;

        private void remove() {
            if (expiry != null) expiry.cancel();
            for (Entity part : parts) {
                if (part.isValid()) part.remove();
            }
            parts.clear();
            stones.remove(this);
        }
    }
}
