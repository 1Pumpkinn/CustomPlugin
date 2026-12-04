package net.rose.customPlugin.weapon.shadowdagger;

import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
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
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/**
 * The Shadow Dagger's throw: a copy of the dagger flies at what the owner is looking at. On a hit it deals one heart
 * of true damage and blinds the victim for two seconds. The dagger in the owner's hand never leaves it.
 */
public final class ShadowDaggerEffect {

    private static final double DAMAGE = 2.0;
    private static final int BLINDNESS_TICKS = 40;
    private static final double THROW_SPEED = 1.8;
    private static final int THROW_MAX_TICKS = 25;
    private static final double AIM_RANGE = 40.0;
    private static final double AIM_RAY_SIZE = 0.5;
    private static final double HIT_MARGIN = 0.3;
    private static final double MODEL_CENTER = 0.35;

    private static final Particle.DustOptions SHADOW_DUST = new Particle.DustOptions(Color.fromRGB(45, 10, 70), 1.2f);

    private final JavaPlugin plugin;
    private final DeathMessages deaths;
    private final Set<ItemDisplay> flying = new HashSet<>();

    public ShadowDaggerEffect(JavaPlugin plugin, DeathMessages deaths) {
        this.plugin = plugin;
        this.deaths = deaths;
    }

    public void throwDagger(Player owner, ItemStack weaponItem) {
        Location eye = owner.getEyeLocation();
        Vector look = eye.getDirection();
        Location start = eye.clone().add(look.clone().multiply(0.6)).subtract(0, 0.25, 0);

        Vector velocity = aimPoint(owner, eye, look).subtract(start.toVector());
        if (velocity.lengthSquared() < 1.0) velocity = look.clone();
        velocity.normalize().multiply(THROW_SPEED);

        ItemStack shown = weaponItem.clone();
        shown.setAmount(1);
        ItemDisplay display = start.getWorld().spawn(start, ItemDisplay.class, d -> {
            d.setItemStack(shown);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTeleportDuration(1);
            d.setPersistent(false);
        });
        point(display, velocity);

        World world = start.getWorld();
        world.playSound(start, Sound.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 0.8f, 1.5f);
        world.playSound(start, Sound.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 0.4f, 1.8f);

        launch(owner, display, velocity);
    }

    public void removeAll() {
        for (ItemDisplay display : new ArrayList<>(flying)) {
            display.remove();
        }
        flying.clear();
    }

    private static void point(ItemDisplay display, Vector direction) {
        Vector3f dir = new Vector3f((float) direction.getX(), (float) direction.getY(), (float) direction.getZ()).normalize();
        Quaternionf rotation = new Quaternionf().rotationTo(new Vector3f(0, 1, 0), dir);
        display.setTransformation(new Transformation(
                new Vector3f(), rotation, new Vector3f(1f), new Quaternionf()));
    }

    private static Location modelPosition(Location tip, Vector direction) {
        return tip.clone().subtract(direction.clone().normalize().multiply(MODEL_CENTER));
    }

    private static Vector aimPoint(Player owner, Location eye, Vector look) {
        World world = eye.getWorld();
        RayTraceResult blocks = world.rayTraceBlocks(eye, look, AIM_RANGE, FluidCollisionMode.NEVER, true);
        double reach = blocks == null ? AIM_RANGE : blocks.getHitPosition().distance(eye.toVector());

        RayTraceResult entity = world.rayTraceEntities(eye, look, reach, AIM_RAY_SIZE,
                e -> Targets.isValidTarget(owner, e));
        if (entity != null && entity.getHitEntity() instanceof LivingEntity target) {
            return target.getLocation().toVector().add(new Vector(0, target.getHeight() * 0.55, 0));
        }
        if (blocks != null) return blocks.getHitPosition();
        return eye.toVector().add(look.clone().multiply(AIM_RANGE));
    }

    private void launch(Player owner, ItemDisplay display, Vector velocity) {
        flying.add(display);

        new BukkitRunnable() {
            private int ticks = 0;
            private Location tip = display.getLocation();

            @Override
            public void run() {
                if (!display.isValid() || !owner.isOnline() || ticks++ >= THROW_MAX_TICKS) {
                    end(display, null);
                    cancel();
                    return;
                }

                World world = tip.getWorld();
                double length = velocity.length();
                Vector direction = velocity.clone().multiply(1.0 / length);

                RayTraceResult wall = world.rayTraceBlocks(tip, direction, length, FluidCollisionMode.NEVER, true);
                double reach = wall == null ? length : wall.getHitPosition().distance(tip.toVector());

                LivingEntity victim = firstHit(owner, tip, direction, reach);
                if (victim != null) {
                    hit(owner, victim);
                    end(display, victim.getLocation().add(0, victim.getHeight() * 0.55, 0));
                    cancel();
                    return;
                }
                if (wall != null) {
                    Location stop = wall.getHitPosition().toLocation(world);
                    world.playSound(stop, Sound.ITEM_TRIDENT_HIT_GROUND, SoundCategory.PLAYERS, 0.8f, 1.6f);
                    end(display, stop);
                    cancel();
                    return;
                }

                tip = tip.clone().add(velocity);
                display.teleport(modelPosition(tip, direction));
                world.spawnParticle(Particle.DUST, tip, 2, 0.04, 0.04, 0.04, 0.0, SHADOW_DUST);
                if (ticks % 2 == 0) {
                    world.spawnParticle(Particle.SMOKE, tip, 1, 0.05, 0.05, 0.05, 0.0);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private static LivingEntity firstHit(Player owner, Location from, Vector direction, double reach) {
        Vector origin = from.toVector();
        Location middle = from.clone().add(direction.clone().multiply(reach / 2));
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity candidate : from.getWorld().getNearbyLivingEntities(middle, reach / 2 + 2.0)) {
            if (!Targets.isValidTarget(owner, candidate)) continue;

            BoundingBox box = candidate.getBoundingBox().expand(HIT_MARGIN);
            double distance;
            if (box.contains(origin)) {
                distance = 0;
            } else {
                RayTraceResult ray = box.rayTrace(origin, direction, reach);
                if (ray == null) continue;
                distance = ray.getHitPosition().distance(origin);
            }
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    private void hit(Player owner, LivingEntity victim) {
        deaths.mark(victim, owner, DeathMessages.SHADOW_DAGGER);
        boolean damaged = TrueDamage.of(DAMAGE).attacker(owner).type(DamageType.MAGIC).apply(victim);
        if (damaged && !victim.isDead()) {
            victim.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, BLINDNESS_TICKS, 0, false, true, true));
        }
    }

    private void end(ItemDisplay display, Location burst) {
        flying.remove(display);
        Location at = burst != null ? burst : display.isValid() ? display.getLocation() : null;
        if (at != null) {
            World world = at.getWorld();
            world.spawnParticle(Particle.SMOKE, at, burst != null ? 14 : 5, 0.2, 0.2, 0.2, 0.03);
            if (burst != null) {
                world.spawnParticle(Particle.DUST, at, 10, 0.25, 0.25, 0.25, 0.0, SHADOW_DUST);
                world.playSound(at, Sound.ENTITY_PLAYER_ATTACK_CRIT, SoundCategory.PLAYERS, 0.7f, 1.4f);
            }
        }
        if (display.isValid()) display.remove();
    }
}
