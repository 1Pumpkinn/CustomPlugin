package net.rose.customplugin.weapon.magneticdisc;

import net.rose.customplugin.api.weapon.HeldWeapon;
import net.rose.customplugin.api.PrimedAbility;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.feature.spawn.AbilityZone;
import net.rose.customplugin.weapon.disc.DiscHooks;
import net.rose.customplugin.weapon.disc.ThrownDiscListener;
import net.rose.customplugin.weapon.disc.ZeusDiscFlight;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * <ul>
 *   <li>Passive: disc hits pull targets towards you.</li>
 *   <li>F: primes the next throw to bind 2+ enemies (up to {@link #MAX_BOUND}) together around their centre.</li>
 * </ul>
 */
public final class MagneticDiscListener extends ThrownDiscListener<MagneticDisc> {

    private static final long BIND_COOLDOWN_MS = 20_000;
    private static final int BIND_TICKS = 100;
    /** Max enemies per bind. */
    private static final int MAX_BOUND = 6;
    private static final double MAX_GAP = 1.0;
    /** Max distance from the group centre. */
    private static final double MAX_RADIUS = MAX_GAP / 2.0;
    private static final double MAX_BIND_PULL = 0.5;
    private static final double PULL_STRENGTH = 0.9;
    private static final double PULL_LIFT = 0.25;

    private final PrimedAbility bind;
    private final Set<BukkitTask> bindTasks = new HashSet<>();
    /** Active bind groups. */
    private final List<List<LivingEntity>> activeBinds = new ArrayList<>();

    public MagneticDiscListener(WeaponContext context, MagneticDisc disc) {
        super(context, disc);
        this.bind = primedAbility("magnetic_bind", "Magnetic Bind", BIND_COOLDOWN_MS);
    }

    /** F primes the next throw. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (bind.prime(player)) {
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.6f, 1.6f);
        }
    }

    /** Ends flights and binds on disable. */
    @Override
    public void shutdown() {
        super.shutdown();
        for (BukkitTask task : new ArrayList<>(bindTasks)) task.cancel();
        bindTasks.clear();
        activeBinds.clear();
    }

    /** Removed here since an instant respawn could otherwise stay bound. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onBoundDeath(EntityDeathEvent event) {
        LivingEntity dead = event.getEntity();
        for (List<LivingEntity> group : activeBinds) {
            group.remove(dead);
        }
    }

    @Override
    protected PrimedAbility throwAbility() {
        return bind;
    }

    @Override
    protected ZeusDiscFlight launch(Player player, HeldWeapon held, boolean primed, Consumer<ZeusDiscFlight> onEnd) {
        return ZeusDiscFlight.launch(plugin, null, deaths, onEnd,
                player, held.item(), held.slot(), false, weapon.key().getKey(), false, 1.0, new Throw(primed));
    }

    /** One throw: pulls hits and binds them if primed. */
    private final class Throw implements DiscHooks {
        private final boolean primed;
        private final List<LivingEntity> hit = new ArrayList<>();
        private boolean bound;

        private Throw(boolean primed) {
            this.primed = primed;
        }

        @Override
        public void onHit(Player owner, LivingEntity target) {
            pull(owner, target);
            if (!primed || hit.contains(target) || hit.size() >= MAX_BOUND) return;
            hit.add(target);
            if (!bound && hit.size() >= 2) {
                bound = true;
                stick(owner, hit); // live list, so later hits join
            }
        }

        @Override
        public void onEnd(Player owner) {
            // binds run on their own task
        }
    }

    /** Passive pull. */
    private void pull(Player owner, LivingEntity target) {
        Vector toOwner = owner.getLocation().toVector().subtract(target.getLocation().toVector());
        toOwner.setY(0);
        if (toOwner.lengthSquared() < 1.0E-4) return;
        Vector push = toOwner.normalize().multiply(PULL_STRENGTH).setY(PULL_LIFT);
        target.setVelocity(push);
        target.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, target.getLocation().add(0, 1, 0), 10, 0.3, 0.5, 0.3, 0.05);
    }

    /** Draws the group to its centre for {@link #BIND_TICKS} ticks. */
    private void stick(Player owner, List<LivingEntity> group) {
        owner.getWorld().playSound(group.get(0).getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 1f, 1.5f);
        activeBinds.add(group);
        BukkitTask[] self = new BukkitTask[1];
        self[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, new Runnable() {
            private int ticks = 0;

            @Override
            public void run() {
                group.removeIf(MagneticDiscListener::unbound);
                if (ticks++ >= BIND_TICKS || group.size() < 2) {
                    self[0].cancel();
                    bindTasks.remove(self[0]);
                    activeBinds.removeIf(other -> other == group);
                    return;
                }
                gather(group);
            }
        }, 1L, 1L);
        bindTasks.add(self[0]);
    }

    /** Offline, dead or in spawn. */
    private static boolean unbound(LivingEntity entity) {
        return Targets.isGone(entity) || AbilityZone.contains(entity);
    }

    /** Pulls the group together and draws the links. */
    private void gather(List<LivingEntity> group) {
        World world = group.get(0).getWorld();
        Vector centre = new Vector();
        int count = 0;
        for (LivingEntity entity : group) {
            if (!entity.getWorld().equals(world)) continue; // changed dimension
            centre.add(middle(entity));
            count++;
        }
        if (count < 2) return;
        centre.multiply(1.0 / count);

        for (LivingEntity entity : group) {
            if (!entity.getWorld().equals(world)) continue;
            Vector middle = middle(entity);
            Vector delta = centre.clone().subtract(middle);
            double distance = delta.length();
            if (distance > MAX_RADIUS) {
                double pull = Math.min(MAX_BIND_PULL, (distance - MAX_RADIUS) * 0.4);
                Vector push = delta.multiply(pull / distance);
                entity.setVelocity(new Vector(push.getX(), entity.getVelocity().getY() + push.getY() * 0.5, push.getZ()));
            }
            link(world, middle, centre, distance);
        }
    }

    private static Vector middle(LivingEntity entity) {
        return entity.getLocation().add(0, entity.getHeight() * 0.5, 0).toVector();
    }

    /** Spark line to the bind centre. */
    private static void link(World world, Vector from, Vector to, double distance) {
        int steps = Math.max(2, (int) Math.ceil(distance * 3));
        Vector delta = to.clone().subtract(from);
        for (int i = 0; i <= steps; i++) {
            Vector point = from.clone().add(delta.clone().multiply((double) i / steps));
            world.spawnParticle(Particle.ELECTRIC_SPARK, point.getX(), point.getY(), point.getZ(), 1, 0, 0, 0, 0);
        }
    }
}
