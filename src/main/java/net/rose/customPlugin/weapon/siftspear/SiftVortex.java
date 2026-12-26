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
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * Sneak + F with the Sift Spear: hold sneak to charge while souls spiral in, then let go (or reach full charge) to
 * release a vortex around you that drags enemies to its centre, damages them three times and marks them. Radius and
 * damage grow with the charge. Letting go too early, putting the spear away or entering spawn cancels it for free.
 */
final class SiftVortex {

    private static final String ID = "sift_vortex";
    private static final String LABEL = "Sift Vortex";
    private static final long COOLDOWN_MS = 30_000;

    private static final int FULL_CHARGE_TICKS = 40;  // 2s
    private static final int MIN_CHARGE_TICKS = 10;   // 0.5s
    private static final double MIN_RADIUS = 3.0;     // plus up to this much again at full charge
    private static final double FULL_DAMAGE = 8.0;    // 4 hearts over the three pulses at full charge
    private static final int VORTEX_TICKS = 30;
    private static final int PULSE_EVERY_TICKS = 10;
    private static final int PULL_EVERY_TICKS = 4;
    private static final double MAX_PULL = 0.5;       // blocks per tick

    private final JavaPlugin plugin;
    private final CooldownBars cooldowns;
    private final DeathMessages deaths;
    private final SiftSpear spear;
    private final SiftMarks marks;
    private final Map<UUID, BukkitRunnable> charging = new HashMap<>();
    private final Set<BukkitRunnable> vortexes = new HashSet<>();

    SiftVortex(JavaPlugin plugin, CooldownBars cooldowns, DeathMessages deaths, SiftSpear spear, SiftMarks marks) {
        this.plugin = plugin;
        this.cooldowns = cooldowns;
        this.deaths = deaths;
        this.spear = spear;
        this.marks = marks;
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
                drawCharge(player, progress, ticks);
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
    }

    /** Souls spiralling in to the player, more of them and faster as the charge builds. */
    private void drawCharge(Player player, double progress, int ticks) {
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
        if (ticks % 4 == 0) {
            feet.getWorld().spawnParticle(Particle.SCULK_SOUL, feet.clone().add(0, 0.8, 0), 1, 0.4, 0.5, 0.4, 0.02);
        }
    }

    private void release(Player caster, double charge) {
        Location centre = caster.getLocation();
        World world = centre.getWorld();
        double radius = MIN_RADIUS + MIN_RADIUS * charge;
        double pulseDamage = FULL_DAMAGE * charge / (VORTEX_TICKS / PULSE_EVERY_TICKS);
        world.playSound(centre, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.6f, 1.4f);
        world.playSound(centre, Sound.ITEM_TRIDENT_RIPTIDE_3, 1f, 0.8f);

        burst(centre, radius);

        BukkitRunnable vortex = new BukkitRunnable() {
            private int ticks = 0;

            @Override
            public void run() {
                if (!caster.isOnline() || caster.isDead() || !caster.getWorld().equals(world) || ticks > VORTEX_TICKS) {
                    vortexes.remove(this);
                    cancel();
                    return;
                }
                drawVortex(centre, radius, ticks);
                boolean pulse = ticks > 0 && ticks % PULSE_EVERY_TICKS == 0;
                if (pulse || ticks % PULL_EVERY_TICKS == 0) strike(caster, centre, radius, pulse ? pulseDamage : 0);
                ticks++;
            }
        };
        vortexes.add(vortex);
        vortex.runTaskTimer(plugin, 0L, 1L);
    }

    /** Pulls everyone in the vortex toward the centre; with {@code damage} above 0, hurts and marks them too. */
    private void strike(Player caster, Location centre, double radius, double damage) {
        Location middle = centre.clone().add(0, 1.0, 0);
        for (LivingEntity entity : centre.getNearbyLivingEntities(radius, 2.5, radius)) {
            if (!Targets.canTarget(caster, entity)) continue;
            Vector toTarget = entity.getLocation().add(0, entity.getHeight() / 2, 0).toVector().subtract(middle.toVector());
            double length = toTarget.length();
            if (length > 0.01 && middle.getWorld().rayTraceBlocks(middle, toTarget.normalize(), length,
                    FluidCollisionMode.NEVER, true) != null) continue; // behind a wall

            if (damage > 0) {
                deaths.mark(entity, caster, spear);
                if (TrueDamage.of(damage).attacker(caster).type(DamageType.PLAYER_ATTACK).apply(entity)
                        && !entity.isDead()) {
                    marks.mark(caster, entity);
                }
            }
            Vector pull = centre.toVector().subtract(entity.getLocation().toVector()).setY(0);
            double distance = pull.length();
            if (distance > 1.0 && !entity.isDead()) {
                entity.setVelocity(pull.normalize().multiply(Math.min(MAX_PULL, distance * 0.12)).setY(0.08));
            }
        }
    }

    /** The explosion: a flash in the middle and a ring of soul fire thrown out to the edge. */
    private void burst(Location centre, double radius) {
        World world = centre.getWorld();
        Location middle = centre.clone().add(0, 0.6, 0);
        world.spawnParticle(Particle.EXPLOSION, middle, 3, 0.6, 0.3, 0.6, 0);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 60; i++) {
            double angle = random.nextDouble(Math.PI * 2);
            fling(Particle.SOUL_FIRE_FLAME, middle, Math.cos(angle), random.nextDouble(-0.05, 0.25), Math.sin(angle),
                    radius * random.nextDouble(0.05, 0.11));
        }
        world.spawnParticle(Particle.SCULK_SOUL, middle, 20, radius / 3, 0.5, radius / 3, 0.08);
    }

    /** Souls circling the vortex and drifting toward its centre. Uneven on purpose, so it doesn't look stamped. */
    private void drawVortex(Location centre, double radius, int ticks) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 5; i++) {
            double angle = ticks * 0.3 + i * Math.PI * 2 / 5 + random.nextDouble(-0.3, 0.3);
            double r = radius * random.nextDouble(0.5, 1.0);
            Location at = centre.clone().add(Math.cos(angle) * r, random.nextDouble(0.2, 1.0), Math.sin(angle) * r);
            fling(Particle.SOUL_FIRE_FLAME, at, -Math.sin(angle) - Math.cos(angle) * 0.5, 0,
                    Math.cos(angle) - Math.sin(angle) * 0.5, random.nextDouble(0.12, 0.22));
        }
        if (ticks % 3 == 0) {
            centre.getWorld().spawnParticle(Particle.SOUL, centre.clone().add(0, 0.3, 0), 2,
                    radius / 2, 0.2, radius / 2, 0.04);
        }
    }

    /** One particle moving along a direction (a count of 0 makes the offsets its velocity). */
    private static void fling(Particle particle, Location at, double x, double y, double z, double speed) {
        at.getWorld().spawnParticle(particle, at, 0, x, y, z, speed);
    }
}
