package net.rose.customPlugin.weapon.siftspear;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.api.cooldown.CooldownBars;
import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Targets;
import net.rose.customPlugin.spawn.AbilityZone;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * Sneak + F with the Sift Spear: hold sneak to charge while souls spiral in, then let go (or reach full charge) to
 * shoot out a swirl on the ground that damages everyone inside at once and drags them toward its centre.
 * It marks nobody. Radius and damage grow with the charge. Letting go too early, putting the spear away or entering
 * spawn cancels it for free.
 */
final class SiftVortex {

    private static final String ID = "sift_vortex";
    private static final String LABEL = "Sift Vortex";
    private static final long COOLDOWN_MS = 30_000;

    private static final int FULL_CHARGE_TICKS = 40;  // 2s
    private static final int MIN_CHARGE_TICKS = 10;   // 0.5s
    private static final double MIN_RADIUS = 3.0;     // plus up to this much again at full charge
    private static final double FULL_DAMAGE = 8.0;    // 4 hearts from the swirl at full charge
    private static final int SWIRL_TICKS = 20;
    private static final int SWIRL_HIT_TICK = 4;      // when the swirl has opened to full size
    private static final int EDGE_POINTS = 32;
    private static final int PULL_EVERY_TICKS = 4;
    private static final double MAX_PULL = 0.5;       // blocks per tick

    private final JavaPlugin plugin;
    private final CooldownBars cooldowns;
    private final DeathMessages deaths;
    private final SiftSpear spear;
    private final Map<UUID, BukkitRunnable> charging = new HashMap<>();
    private final Set<BukkitRunnable> vortexes = new HashSet<>();
    private final Set<ItemDisplay> sprites = new HashSet<>();
    private final SiftVortexAnimation animation;

    SiftVortex(JavaPlugin plugin, CooldownBars cooldowns, DeathMessages deaths, SiftSpear spear) {
        this.plugin = plugin;
        this.cooldowns = cooldowns;
        this.deaths = deaths;
        this.spear = spear;
        this.animation = new SiftVortexAnimation(plugin);
    }

    boolean isCharging(Player player) {
        return charging.containsKey(player.getUniqueId());
    }

    /** @param wields whether the player still holds the spear */
    void charge(Player player, Predicate<Player> wields) {
        if (cooldowns.isOnCooldown(player, ID)) return; // the boss bar already shows the time left
        cooldowns.prime(player, ID, LABEL);

        BukkitRunnable task = new BukkitRunnable() {
            private int ticks = 0;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || !wields.test(player) || AbilityZone.contains(player)) {
                    cancelCharge(player);
                    return;
                }
                boolean released = !player.isSneaking();
                if (released && ticks < MIN_CHARGE_TICKS) {
                    cancelCharge(player);
                    return;
                }
                if (released || ticks >= FULL_CHARGE_TICKS) {
                    cancelCharge(player);
                    cooldowns.start(player, ID, LABEL, COOLDOWN_MS);
                    release(player, (double) ticks / FULL_CHARGE_TICKS);
                    return;
                }
                double progress = (double) ticks / FULL_CHARGE_TICKS;
                cooldowns.updatePrimed(player, ID, Component.text(LABEL + " - charging", NamedTextColor.WHITE),
                        (float) progress);
                drawCharge(player, progress);
                if (ticks % 8 == 0) {
                    player.getWorld().playSound(player.getLocation(), Sound.BLOCK_BEACON_AMBIENT, 1f,
                            (float) (0.8 + progress));
                }
                ticks++;
            }
        };
        charging.put(player.getUniqueId(), task);
        task.runTaskTimer(plugin, 0L, 1L);
    }

    /** Stops a charge without releasing it. Does nothing if the player isn't charging. */
    void cancelCharge(Player player) {
        BukkitRunnable task = charging.remove(player.getUniqueId());
        if (task == null) return;
        task.cancel();
        cooldowns.unprime(player, ID);
    }

    void shutdown() {
        charging.values().forEach(BukkitRunnable::cancel);
        charging.clear();
        vortexes.forEach(BukkitRunnable::cancel);
        vortexes.clear();
        sprites.forEach(ItemDisplay::remove);
        sprites.clear();
    }

    /** Souls spiralling in to the player, more of them and faster as the charge builds. */
    private void drawCharge(Player player, double progress) {
        Location feet = player.getLocation();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int souls = 1 + (int) (progress * 3);
        for (int i = 0; i < souls; i++) {
            double angle = random.nextDouble(Math.PI * 2);
            double radius = random.nextDouble(2.0, 4.5);
            Location from = feet.clone().add(Math.cos(angle) * radius, random.nextDouble(0.1, 1.2),
                    Math.sin(angle) * radius);
            // Mostly sideways with some pull inward, so the path curls.
            fling(Particle.SOUL_FIRE_FLAME, from, -Math.sin(angle) - Math.cos(angle) * 0.9, 0.05,
                    Math.cos(angle) - Math.sin(angle) * 0.9, 0.08 + progress * 0.12);
        }
    }

    private void release(Player caster, double charge) {
        Location centre = caster.getLocation();
        World world = centre.getWorld();
        double radius = MIN_RADIUS + MIN_RADIUS * charge;
        double damage = FULL_DAMAGE * charge;
        world.playSound(centre, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.6f, 1.4f);
        world.playSound(centre, Sound.ITEM_TRIDENT_RIPTIDE_3, 1f, 0.8f);

        ItemDisplay sprite = animation.spawn(centre);
        sprites.add(sprite);
        BukkitRunnable vortex = new BukkitRunnable() {
            private int ticks = 0;

            @Override
            public void run() {
                if (!caster.isOnline() || caster.isDead() || !caster.getWorld().equals(world) || ticks >= SWIRL_TICKS) {
                    vortexes.remove(this);
                    sprites.remove(sprite);
                    sprite.remove();
                    cancel();
                    return;
                }
                animation.play(sprite, radius, ticks, SWIRL_TICKS);
                if (ticks >= SWIRL_HIT_TICK && ticks % 2 == 0) drawEdge(centre, radius); // only once fully open
                if (ticks == SWIRL_HIT_TICK) damageArea(caster, centre, radius, damage);
                if (ticks >= SWIRL_HIT_TICK && ticks % PULL_EVERY_TICKS == 0) pull(caster, centre, radius);
                ticks++;
            }
        };
        vortexes.add(vortex);
        vortex.runTaskTimer(plugin, 0L, 1L);
    }

    /** A ring of soul flames marking the outer edge of the swirl. */
    private void drawEdge(Location centre, double radius) {
        for (int i = 0; i < EDGE_POINTS; i++) {
            double angle = Math.PI * 2 * i / EDGE_POINTS;
            Location at = centre.clone().add(Math.cos(angle) * radius, 0.2, Math.sin(angle) * radius);
            centre.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, at, 1, 0, 0, 0, 0);
        }
    }

    /** Drags everyone in range toward the centre, while the swirl is out. */
    private void pull(Player caster, Location centre, double radius) {
        for (LivingEntity entity : targetsIn(caster, centre, radius)) {
            Vector pull = centre.toVector().subtract(entity.getLocation().toVector()).setY(0);
            double distance = pull.length();
            if (distance > 1.0) {
                entity.setVelocity(pull.normalize().multiply(Math.min(MAX_PULL, distance * 0.12)).setY(0.08));
            }
        }
    }

    /** The swirl's hit: damages everyone in range once. */
    private void damageArea(Player caster, Location centre, double radius, double damage) {
        for (LivingEntity entity : targetsIn(caster, centre, radius)) {
            deaths.mark(entity, caster, spear); // credits a kill to the spear (not a Sift mark)
            TrueDamage.of(damage).attacker(caster).type(DamageType.PLAYER_ATTACK).apply(entity);
        }
    }

    /** Living entities in range that the caster may affect and that no wall shields from the centre. */
    private List<LivingEntity> targetsIn(Player caster, Location centre, double radius) {
        Location middle = centre.clone().add(0, 1.0, 0);
        List<LivingEntity> targets = new ArrayList<>();
        for (LivingEntity entity : centre.getNearbyLivingEntities(radius, 2.5, radius)) {
            if (!Targets.canTarget(caster, entity)) continue;
            Vector toTarget = entity.getLocation().add(0, entity.getHeight() / 2, 0).toVector().subtract(middle.toVector());
            double length = toTarget.length();
            if (length > 0.01 && middle.getWorld().rayTraceBlocks(middle, toTarget.normalize(), length,
                    FluidCollisionMode.NEVER, true) != null) continue; // behind a wall
            targets.add(entity);
        }
        return targets;
    }

    /** One particle moving along a direction (a count of 0 makes the offsets its velocity). */
    private static void fling(Particle particle, Location at, double x, double y, double z, double speed) {
        at.getWorld().spawnParticle(particle, at, 0, x, y, z, speed);
    }
}
