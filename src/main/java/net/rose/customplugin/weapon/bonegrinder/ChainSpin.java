package net.rose.customplugin.weapon.bonegrinder;

import net.rose.customplugin.api.OffhandRouter;
import net.rose.customplugin.api.damage.DeathMessages;
import net.rose.customplugin.api.damage.ShieldBlocking;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.target.Targets;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The spinning chain. {@link #hold} is called for every right-click the player sends with the saw in hand, and the
 * client repeats that click about every 4 ticks while the button is down, so a chain that has not been clicked for
 * {@link #HOLD_GRACE_TICKS} ticks is let go of. The chain winds up for {@link #STARTUP_TICKS} ticks (the grinding
 * pitch rises) and only then hurts anyone: after that everything in front of the player within {@link #RANGE} blocks
 * takes {@link #DAMAGE_PER_SECOND} damage a second, as true damage, one half-heart hit at a time.
 *
 * <p>One task runs while anybody is spinning and stops by itself when nobody is. Per-player state is dropped when the
 * button is released, the saw leaves the main hand, or the player dies or quits.
 */
public final class ChainSpin {

    public static final int STARTUP_TICKS = 20;
    public static final double RANGE = 3.5;
    /** Half a heart a second. Change this to rebalance. */
    public static final double DAMAGE_PER_SECOND = 1.0;

    private static final int DAMAGE_INTERVAL_TICKS = 20;
    private static final double DAMAGE = DAMAGE_PER_SECOND * DAMAGE_INTERVAL_TICKS / 20.0;
    private static final int HOLD_GRACE_TICKS = 6;
    /** Twice as long as an axe disables a shield. */
    private static final int SHIELD_STUN_TICKS = 200;
    private static final double CONE_DEGREES = 50.0;

    private static final double BAR_LENGTH = 1.4;
    private static final double BAR_RADIUS = 0.12;
    private static final double LOOP_LENGTH = 2 * BAR_LENGTH + 2 * Math.PI * BAR_RADIUS;
    private static final int LINKS = 7;
    private static final double SLOW_SPEED = 0.12;
    private static final double FULL_SPEED = 0.75;
    private static final Vector WORLD_UP = new Vector(0, 1, 0);

    private static final Particle.DustOptions CHAIN = new Particle.DustOptions(Color.fromRGB(0xB4B4B4), 0.7f);

    private final JavaPlugin plugin;
    private final DeathMessages deaths;
    private final OffhandRouter router;
    private final Bonegrinder weapon;
    private final Map<UUID, Spin> spinning = new HashMap<>();
    private BukkitTask task;
    private int clock;

    private static final class Spin {
        final int startedAt;
        int lastClick;
        double phase;

        Spin(int now) {
            this.startedAt = now;
            this.lastClick = now;
        }
    }

    public ChainSpin(JavaPlugin plugin, DeathMessages deaths, OffhandRouter router, Bonegrinder weapon) {
        this.plugin = plugin;
        this.deaths = deaths;
        this.router = router;
        this.weapon = weapon;
    }

    /** The player sent a right-click with the saw in hand: start the chain, or keep it going. */
    public void hold(Player player) {
        Spin spin = spinning.get(player.getUniqueId());
        if (spin != null) {
            spin.lastClick = clock;
            return;
        }
        spinning.put(player.getUniqueId(), new Spin(clock));
        player.getWorld().playSound(player.getLocation(), Sound.ITEM_FLINTANDSTEEL_USE, SoundCategory.PLAYERS, 0.8f, 0.6f);
        if (task == null) task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    /** The player left, died or dropped the saw: stop their chain without a sound. */
    public void forget(Player player) {
        spinning.remove(player.getUniqueId());
    }

    public void removeAll() {
        spinning.clear();
        if (task != null) task.cancel();
        task = null;
    }

    private void tick() {
        clock++;
        Iterator<Map.Entry<UUID, Spin>> iterator = spinning.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Spin> entry = iterator.next();
            Spin spin = entry.getValue();
            Player player = plugin.getServer().getPlayer(entry.getKey());

            if (player == null || !player.isOnline() || player.isDead() || !wielding(player)) {
                iterator.remove();
            } else if (clock - spin.lastClick > HOLD_GRACE_TICKS) {
                if (clock - spin.startedAt >= STARTUP_TICKS) {
                    player.getWorld().playSound(player.getLocation(), Sound.BLOCK_PISTON_CONTRACT, SoundCategory.PLAYERS, 0.5f, 1.8f);
                }
                iterator.remove();
            } else {
                spin(player, spin);
            }
        }
        if (spinning.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    private boolean wielding(Player player) {
        return router.wields(player, weapon);
    }

    private void spin(Player player, Spin spin) {
        int age = clock - spin.startedAt;
        double windUp = Math.min(1.0, age / (double) STARTUP_TICKS);
        boolean running = age >= STARTUP_TICKS;

        spin.phase = (spin.phase + SLOW_SPEED + (FULL_SPEED - SLOW_SPEED) * windUp * windUp) % LOOP_LENGTH;
        Location tip = drawChain(player, spin.phase);

        if (age % 4 == 0) {
            float pitch = running ? 1.1f + 0.15f * (age % 8 == 0 ? 1 : 0) : (float) (0.5 + 0.6 * windUp);
            player.getWorld().playSound(player.getLocation(), Sound.BLOCK_GRINDSTONE_USE, SoundCategory.PLAYERS, 0.6f, pitch);
        }
        if (!running) return;

        if (age % 3 == 0) player.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, tip, 1, 0.05, 0.05, 0.05, 0.02);
        if ((age - STARTUP_TICKS) % DAMAGE_INTERVAL_TICKS == 0) shred(player);
    }

    /** Draws the chain as a few links running round the bar. Returns the tip of the bar. */
    private Location drawChain(Player player, double phase) {
        Location eye = player.getEyeLocation();
        Vector look = eye.getDirection();
        Vector right = look.clone().crossProduct(WORLD_UP);
        if (right.lengthSquared() < 1.0e-6) right = new Vector(1, 0, 0);
        right.normalize();
        Vector up = right.clone().crossProduct(look).normalize();

        Location origin = eye.clone().add(look.clone().multiply(0.6)).add(right.clone().multiply(0.3)).subtract(up.clone().multiply(0.45));
        for (int link = 0; link < LINKS; link++) {
            double[] at = along((phase + link * LOOP_LENGTH / LINKS) % LOOP_LENGTH);
            Location where = origin.clone().add(look.clone().multiply(at[0])).add(up.clone().multiply(at[1]));
            player.getWorld().spawnParticle(Particle.DUST, where, 1, 0, 0, 0, 0, CHAIN);
        }
        return origin.clone().add(look.clone().multiply(BAR_LENGTH + BAR_RADIUS));
    }

    /** A point {@code s} along the loop the chain runs on: forward along the top of the bar, round the tip, back along the bottom, round the base. */
    private static double[] along(double s) {
        double half = Math.PI * BAR_RADIUS;
        if (s < BAR_LENGTH) return new double[]{s, BAR_RADIUS};
        s -= BAR_LENGTH;
        if (s < half) {
            double angle = s / BAR_RADIUS;
            return new double[]{BAR_LENGTH + BAR_RADIUS * Math.sin(angle), BAR_RADIUS * Math.cos(angle)};
        }
        s -= half;
        if (s < BAR_LENGTH) return new double[]{BAR_LENGTH - s, -BAR_RADIUS};
        s -= BAR_LENGTH;
        double angle = s / BAR_RADIUS;
        return new double[]{-BAR_RADIUS * Math.sin(angle), -BAR_RADIUS * Math.cos(angle)};
    }

    private void shred(Player player) {
        for (LivingEntity victim : targetsInFront(player)) {
            if (victim instanceof Player blocker && stunShield(player, blocker)) continue;
            deaths.mark(victim, player, weapon);
            if (!TrueDamage.of(DAMAGE).attacker(player).type(DamageType.PLAYER_ATTACK).apply(victim)) continue;

            if (!victim.isDead()) {
                // A knockback on every hit would push the target out of reach: hold them against the saw.
                Vector velocity = victim.getVelocity();
                victim.setVelocity(new Vector(0, Math.min(velocity.getY(), 0.0), 0));
            }
            Location hitAt = victim.getLocation().add(0, victim.getHeight() * 0.6, 0);
            victim.getWorld().spawnParticle(Particle.BLOCK, hitAt, 8, 0.2, 0.3, 0.2, 0.1, Material.BONE_BLOCK.createBlockData());
            victim.getWorld().playSound(hitAt, Sound.BLOCK_BONE_BLOCK_BREAK, SoundCategory.PLAYERS, 0.7f, 0.8f);
        }
    }

    /** If the saw lands on a raised shield, the shield stops that hit and is disabled. */
    private boolean stunShield(Player attacker, Player victim) {
        Vector toVictim = victim.getLocation().toVector().subtract(attacker.getLocation().toVector());
        if (!ShieldBlocking.tryBlock(victim, toVictim, DAMAGE)) return false;

        victim.setCooldown(Material.SHIELD, SHIELD_STUN_TICKS);
        victim.clearActiveItem();
        victim.getWorld().playSound(victim.getLocation(), Sound.ITEM_SHIELD_BREAK, SoundCategory.PLAYERS, 1f, 1f);
        return true;
    }

    /**
     * Everyone the chain reaches: inside a cone around where the player looks, and within {@link #RANGE} blocks of the
     * eye measured to the nearest point of their hitbox, so a wide target counts from its edge. Walls stop it.
     */
    private List<LivingEntity> targetsInFront(Player player) {
        Location eye = player.getEyeLocation();
        Vector look = eye.getDirection();
        double minDot = Math.cos(Math.toRadians(CONE_DEGREES));

        List<LivingEntity> reached = new ArrayList<>();
        for (LivingEntity entity : player.getWorld().getNearbyLivingEntities(eye, RANGE + 1.0)) {
            if (!Targets.canTarget(player, entity)) continue;

            BoundingBox box = entity.getBoundingBox();
            Vector nearest = new Vector(
                    clamp(eye.getX(), box.getMinX(), box.getMaxX()),
                    clamp(eye.getY(), box.getMinY(), box.getMaxY()),
                    clamp(eye.getZ(), box.getMinZ(), box.getMaxZ()));
            Vector toTarget = nearest.subtract(eye.toVector());
            double distance = toTarget.length();
            if (distance > RANGE) continue;
            if (distance > 0.3 && toTarget.normalize().dot(look) < minDot) continue;
            if (!player.hasLineOfSight(entity)) continue;
            reached.add(entity);
        }
        return reached;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
