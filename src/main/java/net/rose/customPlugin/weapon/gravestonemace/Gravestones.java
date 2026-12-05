package net.rose.customPlugin.weapon.gravestonemace;

import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.NamespacedKey;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Shulker;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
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
 * The Gravestone Mace's first ability. A gravestone drops in front of the caster: where it lands it deals true damage
 * and knocks every valid target back. A moment later the stone itself rises and stays for {@link #STAND_TICKS}.
 *
 * <p>The stone is drawn with an item display (the gravestone model) and made solid with invisible, inert shulkers (a shulker's hitbox stops
 * players the way a boat does), so no block in the world is ever changed. Every entity is non persistent and is
 * removed when the stone expires or the plugin disables.
 */
public final class Gravestones {

    public static final int STAND_TICKS = 5 * 20;
    public static final double DAMAGE = 6.0;

    private static final double SUMMON_DISTANCE = 3.0;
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

    public void summon(Player owner) {
        Location spot = findSpot(owner);
        World world = spot.getWorld();

        world.playSound(spot, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 0.6f);
        world.spawnParticle(Particle.BLOCK, spot.clone().add(0, 0.3, 0), 50, 1.2, 0.2, 1.2, 0.1, RUBBLE);
        strike(owner, spot);

        plugin.getServer().getScheduler().runTaskLater(plugin, () -> raise(spot), RISE_DELAY_TICKS);
    }

    public void removeAll() {
        for (Stone stone : new ArrayList<>(stones)) stone.remove();
    }

    private Location findSpot(Player owner) {
        World world = owner.getWorld();
        Location feet = owner.getLocation();
        Vector facing = feet.getDirection().setY(0);
        if (facing.lengthSquared() < 1.0E-4) facing = new Vector(0, 0, 1);
        facing.normalize();

        Location chest = feet.clone().add(0, 1.0, 0);
        double distance = SUMMON_DISTANCE;
        RayTraceResult wall = world.rayTraceBlocks(chest, facing, SUMMON_DISTANCE + 1.0, FluidCollisionMode.NEVER, true);
        if (wall != null) {
            double toWall = wall.getHitPosition().distance(chest.toVector());
            distance = Math.min(distance, Math.max(1.5, toWall - 1.0));
        }

        Location above = chest.clone().add(facing.clone().multiply(distance)).add(0, 1.0, 0);
        RayTraceResult ground = world.rayTraceBlocks(above, new Vector(0, -1, 0), 5.0, FluidCollisionMode.NEVER, true);
        double y = ground == null ? feet.getY() : ground.getHitPosition().getY();
        if (y > feet.getY() + 1.5) y = feet.getY();

        Location spot = above.clone();
        spot.setY(y);
        spot.setYaw(feet.getYaw());
        spot.setPitch(0f);
        return spot;
    }

    private void strike(Player owner, Location spot) {
        World world = spot.getWorld();
        Location center = spot.clone().add(0, 1.0, 0);
        for (Entity entity : world.getNearbyEntities(center, IMPACT_RADIUS, IMPACT_RADIUS, IMPACT_RADIUS)) {
            if (!Targets.isValidTarget(owner, entity)) continue;
            LivingEntity target = (LivingEntity) entity;

            deaths.mark(target, owner, deathKey);
            TrueDamage.apply(target, DAMAGE, owner);
            if (Targets.isGone(target)) continue;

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
