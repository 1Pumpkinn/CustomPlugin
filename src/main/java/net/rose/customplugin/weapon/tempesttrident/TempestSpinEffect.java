package net.rose.customplugin.weapon.tempesttrident;

import net.rose.customplugin.api.damage.DeathMessages;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.target.Targets;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Trident orbiting the victim, prongs inward, dealing true damage each tick (same technique as {@link AxeSpinEffect}). */
public final class TempestSpinEffect {

    private static final int DURATION_TICKS = 60;                     // 3s
    /** 2.5 hearts over the spin. */
    private static final double TICK_DAMAGE = 5.0 / DURATION_TICKS;
    /** Gap from hitbox to prongs. */
    private static final double TIP_GAP = 0.6;
    private static final float TRIDENT_SCALE = 1.0f;
    /** Half the model length. */
    private static final double HALF_LENGTH = 0.97 * TRIDENT_SCALE;
    private static final double SPIN_PER_TICK = -Math.toRadians(36);  // 2 orbits per second

    /** Model's prong and spread axes. Change if it flies wrong. */
    private static final Vector3f MODEL_TIP_AXIS = new Vector3f(0f, 0f, 1f);
    private static final Vector3f MODEL_SPREAD_AXIS = new Vector3f(0f, 1f, 0f);

    /** Model centre offset. */
    private static final Vector3f MODEL_CENTER = new Vector3f(0f, 0f, -0.72f);

    private record Active(BukkitTask task, ItemDisplay display) {
    }

    private final JavaPlugin plugin;
    private final DeathMessages deaths;
    private final String deathKey;
    private final Map<UUID, Active> active = new HashMap<>(); // keyed by victim

    public TempestSpinEffect(JavaPlugin plugin, DeathMessages deaths, String deathKey) {
        this.plugin = plugin;
        this.deaths = deaths;
        this.deathKey = deathKey;
    }

    public void start(Player caster, LivingEntity victim) {
        stop(victim);

        World world = victim.getWorld();
        ItemDisplay display = world.spawn(anchor(victim), ItemDisplay.class, d -> {
            d.setItemStack(displayItem());
            // NONE shows the 3D model
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setTransformation(transform(0, orbitRadius(victim)));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTeleportDuration(1);
            d.setInterpolationDuration(2);
            d.setShadowRadius(0f);
            d.setPersistent(false);
            d.setInvulnerable(true);
        });

        world.playSound(victim.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_3, 1f, 1.1f);
        world.playSound(victim.getLocation(), Sound.ITEM_TRIDENT_THUNDER, 0.6f, 1.4f);

        BukkitTask task = new BukkitRunnable() {
            private int ticks = 0;
            private double angle = 0;

            @Override
            public void run() {
                if (!caster.isOnline() || Targets.isGone(victim) || ticks >= DURATION_TICKS
                        || !display.isValid() || !display.getWorld().equals(victim.getWorld())) {
                    stop(victim);
                    return;
                }

                Location centre = anchor(victim);
                double radius = orbitRadius(victim);
                angle += SPIN_PER_TICK;

                display.teleport(centre);
                display.setInterpolationDelay(0);
                display.setInterpolationDuration(2);
                display.setTransformation(transform(angle, radius));

                // undo knockback, and restore i-frame state
                // since TrueDamage wipes it each tick
                Vector velocity = victim.getVelocity();
                int noDamageTicks = victim.getNoDamageTicks();
                double lastDamage = victim.getLastDamage();
                deaths.mark(victim, caster, deathKey);
                if (TrueDamage.of(TICK_DAMAGE).attacker(caster).type(DamageType.MAGIC).apply(victim)) {
                    victim.setVelocity(velocity);
                    if (!victim.isDead()) {
                        victim.setNoDamageTicks(noDamageTicks);
                        victim.setLastDamage(lastDamage);
                    }
                }

                World w = centre.getWorld();
                // prong sparks
                Location tip = orbit(centre, angle, radius - HALF_LENGTH);
                w.spawnParticle(Particle.ELECTRIC_SPARK, tip, 2, 0.15, 0.15, 0.15, 0.05);
                if (ticks % 5 == 0) {
                    w.playSound(centre, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.6f, 0.8f);
                }
                ticks++;
            }
        }.runTaskTimer(plugin, 0L, 1L);

        active.put(victim.getUniqueId(), new Active(task, display));
    }

    public void stop(LivingEntity victim) {
        Active a = active.remove(victim.getUniqueId());
        if (a == null) return;
        a.task().cancel();
        if (a.display().isValid()) a.display().remove();
    }

    /** Removes all on disable. */
    public void removeAll() {
        for (Active a : active.values()) {
            a.task().cancel();
            if (a.display().isValid()) a.display().remove();
        }
        active.clear();
    }

    /** Uses customplugin:tempest_trident. */
    private ItemStack displayItem() {
        ItemStack item = new ItemStack(Material.TRIDENT);
        item.editMeta(meta -> meta.setItemModel(new NamespacedKey(plugin, "tempest_trident")));
        return item;
    }

    /** Victim's chest, no rotation. */
    private static Location anchor(LivingEntity victim) {
        Location loc = victim.getLocation();
        loc.setYaw(0f);
        loc.setPitch(0f);
        return loc.add(0, victim.getHeight() * 0.55, 0);
    }

    private static Location orbit(Location centre, double angle, double radius) {
        return centre.clone().add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
    }

    /** Orbit radius from victim centre. */
    private static double orbitRadius(LivingEntity victim) {
        return victim.getWidth() / 2.0 + TIP_GAP + HALF_LENGTH;
    }

    /** Trident at {@code angle}, prongs pointing inward. */
    private static Transformation transform(double angle, double radius) {
        Vector3f outward = new Vector3f((float) Math.cos(angle), 0f, (float) Math.sin(angle));
        Vector3f inward = new Vector3f(outward).negate();
        Vector3f sideways = new Vector3f(-outward.z, 0f, outward.x);

        // map model axes to world axes
        Matrix3f model = frame(MODEL_SPREAD_AXIS, MODEL_TIP_AXIS);
        Matrix3f world = frame(sideways, inward);
        Quaternionf rotation = new Quaternionf().setFromNormalized(world.mul(model.transpose()));

        // orbit the model centre, not its origin
        Vector3f offset = new Vector3f(outward).mul((float) radius);
        Vector3f centreShift = new Vector3f(MODEL_CENTER).mul(TRIDENT_SCALE).rotate(rotation);
        offset.sub(centreShift);

        return new Transformation(offset, rotation,
                new Vector3f(TRIDENT_SCALE, TRIDENT_SCALE, TRIDENT_SCALE), new Quaternionf());
    }

    /** Orthonormal frame (spread, tip, spread x tip). */
    private static Matrix3f frame(Vector3f spread, Vector3f tip) {
        Vector3f third = new Vector3f(spread).cross(tip);
        return new Matrix3f(spread.x, spread.y, spread.z, tip.x, tip.y, tip.z, third.x, third.y, third.z);
    }
}
