package net.rose.customplugin.weapon.volcanicaxe;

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
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Flaming axe orbiting the caster, damaging and igniting. Smooth because the client interpolates the transformation. */
public final class AxeSpinEffect {

    private static final int DURATION_TICKS = 100;                    // 5s
    private static final double ORBIT_RADIUS = 2.4;                   // axe centre distance
    private static final float AXE_SCALE = 1.8f;
    private static final double HIT_RADIUS = 1.4;
    // ~1.4 orbits/s; negative leads with the blade,
    // flip if it looks backwards
    private static final double SPIN_PER_TICK = -Math.toRadians(26);
    private static final double HIT_DAMAGE = 1.0;                                // half a heart
    private static final int BURN_TICKS = 80;                         // 4s
    private static final int HIT_INTERVAL_TICKS = 15;                 // per victim
    private static final int SHIELD_DISABLE_TICKS = 100;              // 5s, like a vanilla axe

    /** Head direction: 0 outward, 180 inward, ±90 sideways. */
    private static final double FACING_OFFSET_DEGREES = 0;

    private record Active(BukkitTask task, ItemDisplay display) {
    }

    private final JavaPlugin plugin;
    private final DeathMessages deaths;
    private final String deathKey;
    private final Map<UUID, Active> active = new HashMap<>();

    public AxeSpinEffect(JavaPlugin plugin, DeathMessages deaths, String deathKey) {
        this.plugin = plugin;
        this.deaths = deaths;
        this.deathKey = deathKey;
    }

    public void start(Player caster) {
        stop(caster);

        World world = caster.getWorld();
        ItemDisplay display = world.spawn(anchor(caster), ItemDisplay.class, d -> {
            d.setItemStack(displayItem());
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setTransformation(transform(0));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTeleportDuration(1);
            d.setInterpolationDuration(2);
            d.setShadowRadius(0f);
            d.setPersistent(false);
            d.setInvulnerable(true);
        });

        world.playSound(caster.getLocation(), Sound.ITEM_FIRECHARGE_USE, 1f, 0.8f);

        BukkitTask task = new BukkitRunnable() {
            private int ticks = 0;
            private double angle = 0;
            private final Map<UUID, Integer> lastHit = new HashMap<>();

            @Override
            public void run() {
                if (!caster.isOnline() || caster.isDead() || ticks >= DURATION_TICKS
                        || !display.isValid() || !display.getWorld().equals(caster.getWorld())) {
                    stop(caster);
                    return;
                }

                Location centre = anchor(caster);
                double previous = angle;
                angle += SPIN_PER_TICK;

                // follow the caster; client interpolates
                display.teleport(centre);
                display.setInterpolationDelay(0);
                display.setInterpolationDuration(2);
                display.setTransformation(transform(angle));

                // check mid and end of arc so nothing is skipped
                Location pos = orbit(centre, angle, ORBIT_RADIUS);
                Location mid = orbit(centre, (previous + angle) / 2, ORBIT_RADIUS);
                hitAround(caster, mid, lastHit, ticks);
                hitAround(caster, pos, lastHit, ticks);

                // head flames
                Location head = orbit(centre, angle, ORBIT_RADIUS + 0.9);
                World w = head.getWorld();
                w.spawnParticle(Particle.FLAME, head, 3, 0.15, 0.1, 0.15, 0.01);
                w.spawnParticle(Particle.FLAME, orbit(centre, (previous + angle) / 2, ORBIT_RADIUS + 0.9),
                        2, 0.1, 0.1, 0.1, 0.01);
                if (ticks % 3 == 0) {
                    w.spawnParticle(Particle.LAVA, head, 1, 0.2, 0.1, 0.2, 0.0);
                }
                if (ticks % 5 == 0) {
                    w.playSound(pos, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.6f, 0.6f);
                }
                ticks++;
            }
        }.runTaskTimer(plugin, 0L, 1L);

        active.put(caster.getUniqueId(), new Active(task, display));
    }

    /** Uses customplugin:volcanic_axe, else looks like a netherite axe. */
    private ItemStack displayItem() {
        ItemStack item = new ItemStack(Material.NETHERITE_AXE);
        item.editMeta(meta -> meta.setItemModel(new NamespacedKey(plugin, "volcanic_axe")));
        return item;
    }

    public void stop(Player caster) {
        Active a = active.remove(caster.getUniqueId());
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

    /** Caster's chest, no rotation. */
    private static Location anchor(Player caster) {
        Location loc = caster.getLocation();
        loc.setYaw(0f);
        loc.setPitch(0f);
        return loc.add(0, 1.0, 0);
    }

    private static Location orbit(Location centre, double angle, double radius) {
        return centre.clone().add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
    }

    /** Flat axe at {@code angle}, head outward. */
    private static Transformation transform(double angle) {
        Vector3f offset = new Vector3f(
                (float) (Math.cos(angle) * ORBIT_RADIUS), 0f, (float) (Math.sin(angle) * ORBIT_RADIUS));

        // sprite head is at -45 degrees
        float yaw = (float) -(angle + Math.toRadians(45 + FACING_OFFSET_DEGREES));
        Quaternionf rotation = new Quaternionf()
                .rotateY(yaw)
                .rotateX((float) Math.toRadians(-90));

        return new Transformation(offset, rotation,
                new Vector3f(AXE_SCALE, AXE_SCALE, AXE_SCALE), new Quaternionf());
    }

    /** Disables the shield like an axe. */
    private static void breakShield(Player victim) {
        victim.setCooldown(Material.SHIELD, SHIELD_DISABLE_TICKS);
        victim.clearActiveItem();
        victim.getWorld().playSound(victim.getLocation(), Sound.ITEM_SHIELD_BREAK, 1f, 1f);
    }

    private void hitAround(Player caster, Location at, Map<UUID, Integer> lastHit, int ticks) {
        for (LivingEntity entity : at.getNearbyLivingEntities(HIT_RADIUS, HIT_RADIUS, HIT_RADIUS)) {
            if (!Targets.canTarget(caster, entity)) continue;

            Integer last = lastHit.get(entity.getUniqueId());
            if (last != null && ticks - last < HIT_INTERVAL_TICKS) continue;
            lastHit.put(entity.getUniqueId(), ticks);

            if (entity instanceof Player victim && victim.isBlocking()) breakShield(victim);

            deaths.mark(entity, caster, deathKey);
            TrueDamage.of(HIT_DAMAGE).attacker(caster).type(DamageType.MAGIC).apply(entity);
            entity.setFireTicks(Math.max(entity.getFireTicks(), BURN_TICKS));
            entity.getWorld().spawnParticle(Particle.FLAME,
                    entity.getLocation().add(0, 1.0, 0), 12, 0.3, 0.5, 0.3, 0.03);
        }
    }
}
