package net.rose.customPlugin.weapon.shadowdagger;

import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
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
import org.joml.Matrix3f;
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
    private static final double AIM_RAY_SIZE = 0.0;   // exact crosshair, no aim assist
    private static final double HIT_MARGIN = 0.3;
    // The item model is only ~0.67 blocks long and 2px wide, so the flying copy is drawn larger than the held one.
    private static final float MODEL_SCALE = 2.0f;
    // Distance from the display's origin to the middle of the blade along its length (model centre sits 5.38px up).
    private static final double MODEL_CENTER = 0.336 * MODEL_SCALE;
    // The blade is longer on the model's +Z side. true: that side faces down while flying, false: it faces up.
    private static final boolean LONG_HALF_DOWN = true;

    private final JavaPlugin plugin;
    private final DeathMessages deaths;
    private final String deathKey;
    private final Set<ItemDisplay> flying = new HashSet<>();

    public ShadowDaggerEffect(JavaPlugin plugin, DeathMessages deaths, String deathKey) {
        this.plugin = plugin;
        this.deaths = deaths;
        this.deathKey = deathKey;
    }

    public void throwDagger(Player owner, ItemStack weaponItem) {
        Location eye = owner.getEyeLocation();
        Vector look = eye.getDirection();
        Location start = eye.clone().add(look.clone().multiply(0.6)).subtract(0, 0.25, 0);
        // A display entity applies its own yaw/pitch before its transformation. Keep it at zero so the owner's look
        // direction never rotates the model.
        start.setYaw(0f);
        start.setPitch(0f);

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

    /**
     * Points the blade tip (model +Y) along the flight direction like a thrown knife. The roll is pinned to the world,
     * not to where the owner looks: the model's Z axis (the side the blade is longer on) always faces
     * {@link #LONG_HALF_DOWN down or up}, so the flat of the blade (model X) faces sideways and the model never
     * twists. Every throw therefore looks the same, whatever the direction.
     */
    private static void point(ItemDisplay display, Vector direction) {
        Vector3f tip = new Vector3f(
                (float) direction.getX(),
                (float) direction.getY(),
                (float) direction.getZ()
        ).normalize();

        // World up/down with the part along the flight direction removed, so it is perpendicular to the tip.
        Vector3f longHalf = new Vector3f(0f, LONG_HALF_DOWN ? -1f : 1f, 0f);
        longHalf.sub(new Vector3f(tip).mul(longHalf.dot(tip)));
        if (longHalf.lengthSquared() < 1.0e-6f) longHalf.set(0f, 0f, 1f); // thrown straight up or down
        longHalf.normalize();

        Vector3f flat = new Vector3f(tip).cross(longHalf).normalize(); // model X, right handed with Y = tip, Z = longHalf

        Quaternionf rotation = new Quaternionf().setFromNormalized(
                new Matrix3f().setColumn(0, flat).setColumn(1, tip).setColumn(2, longHalf));
        display.setTransformation(new Transformation(
                new Vector3f(),
                rotation,
                new Vector3f(MODEL_SCALE),
                new Quaternionf()));
    }

    private static Location modelPosition(Location tip, Vector direction) {
        return tip.clone().subtract(direction.clone().normalize().multiply(MODEL_CENTER));
    }

    private static Vector aimPoint(Player owner, Location eye, Vector look) {
        World world = eye.getWorld();
        RayTraceResult blocks = world.rayTraceBlocks(eye, look, AIM_RANGE, FluidCollisionMode.NEVER, true);
        double reach = blocks == null ? AIM_RANGE : blocks.getHitPosition().distance(eye.toVector());

        RayTraceResult entity = world.rayTraceEntities(eye, look, reach, AIM_RAY_SIZE,
                e -> Targets.canTarget(owner, e));
        // The exact point under the crosshair, not the middle of whoever is there: the dagger flies straight at it.
        if (entity != null) return entity.getHitPosition();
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
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private static LivingEntity firstHit(Player owner, Location from, Vector direction, double reach) {
        Vector origin = from.toVector();
        Location middle = from.clone().add(direction.clone().multiply(reach / 2));
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity candidate : from.getWorld().getNearbyLivingEntities(middle, reach / 2 + 2.0)) {
            if (!Targets.canTarget(owner, candidate)) continue;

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
        deaths.mark(victim, owner, deathKey);
        boolean damaged = TrueDamage.of(DAMAGE).attacker(owner).type(DamageType.MAGIC).apply(victim);
        if (damaged && !victim.isDead()) {
            victim.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, BLINDNESS_TICKS, 0, false, true, true));
        }
    }

    private void end(ItemDisplay display, Location burst) {
        flying.remove(display);
        if (burst != null) {
            burst.getWorld().playSound(burst, Sound.ENTITY_PLAYER_ATTACK_CRIT, SoundCategory.PLAYERS, 0.7f, 1.4f);
        }
        if (display.isValid()) display.remove();
    }
}
