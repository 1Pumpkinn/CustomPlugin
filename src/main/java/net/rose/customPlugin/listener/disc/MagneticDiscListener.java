package net.rose.customPlugin.listener.disc;

import net.kyori.adventure.bossbar.BossBar;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.HeldWeapon;
import net.rose.customPlugin.api.PrimedAbility;
import net.rose.customPlugin.api.RightClick;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.effect.DiscFlights;
import net.rose.customPlugin.effect.DiscHooks;
import net.rose.customPlugin.effect.ZeusDiscFlight;
import net.rose.customPlugin.item.disc.MagneticDisc;
import net.rose.customPlugin.util.AbilityZone;
import net.rose.customPlugin.util.DeathMessages;
import net.rose.customPlugin.util.Targets;
import org.bukkit.GameMode;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Magnetic Disc, thrown like the Zeus Disc (same flight).
 * <ul>
 *   <li>Passive: whatever the disc hits is pulled towards the thrower.</li>
 *   <li>F primes the next throw: if it hits two or more enemies they are stuck together, kept within a block of
 *       each other, for a few seconds. Enemies hit later in the same throw join the bind, up to {@link #MAX_BOUND}.
 *       No enemy leads the bind: they are all drawn towards their common centre.</li>
 * </ul>
 */
public final class MagneticDiscListener extends AbilityListener<MagneticDisc> {

    private static final long BIND_COOLDOWN_MS = 20_000;
    private static final int BIND_TICKS = 100;
    /** The most enemies one Magnetic Bind can hold together. */
    private static final int MAX_BOUND = 6;
    private static final double MAX_GAP = 1.0;
    /** How far from the group's centre an enemy may be: every enemy inside this is within {@link #MAX_GAP} of the rest. */
    private static final double MAX_RADIUS = MAX_GAP / 2.0;
    private static final double MAX_BIND_PULL = 0.5;
    private static final double PULL_STRENGTH = 0.9;
    private static final double PULL_LIFT = 0.25;

    private final DeathMessages deaths;
    private final PrimedAbility bind;
    private final DiscFlights flights = new DiscFlights();
    private final Set<BukkitTask> bindTasks = new HashSet<>();
    /** The enemies of every bind that is running, so a death can be applied to it. */
    private final List<List<LivingEntity>> activeBinds = new ArrayList<>();

    public MagneticDiscListener(WeaponContext context, MagneticDisc disc) {
        super(context, disc);
        this.deaths = context.deaths();
        this.bind = primedAbility("magnetic_bind", "Magnetic Bind", BossBar.Color.RED, BIND_COOLDOWN_MS);
    }

    /** F with the disc primes the next throw. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (bind.prime(player)) {
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.6f, 1.6f);
        }
    }

    // Not ignoreCancelled: a click on air has no block to use, so Bukkit reports it as cancelled from the start.
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (!RightClick.isUse(event) || !weapon.isWeapon(event.getItem())) return;
        if (RightClick.yieldsToBlock(event)) return;

        event.setCancelled(true);
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR || AbilityZone.contains(player)) return;
        throwDisc(player, event.getHand());
    }

    @Override
    protected void onPlayerQuit(Player player) {
        flights.end(player); // a disc in the air would be lost if the player left
    }

    /** Ends every flight and every bind; call from onDisable. */
    public void shutdown() {
        flights.endAll();
        for (BukkitTask task : new ArrayList<>(bindTasks)) task.cancel();
        bindTasks.clear();
        activeBinds.clear();
    }

    /**
     * Death is handled here and not left to the bind's tick: a player who respawns at once is no longer dead by the
     * next tick, and would otherwise stay bound (and be dragged to their respawn point). Whoever dies just leaves the
     * bind; the rest stay stuck together until fewer than two are left.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onBoundDeath(EntityDeathEvent event) {
        LivingEntity dead = event.getEntity();
        for (List<LivingEntity> group : activeBinds) {
            group.remove(dead);
        }
    }

    private void throwDisc(Player player, EquipmentSlot hand) {
        if (flights.isFlying(player)) return; // one disc, one flight

        HeldWeapon held = HeldWeapon.take(player, hand, weapon);
        if (held == null) return;

        boolean primed = bind.consume(player);
        Throw hooks = new Throw(primed);
        try {
            flights.launch(player, onEnd -> ZeusDiscFlight.launch(plugin, null, deaths, onEnd,
                    player, held.item(), held.slot(), false, weapon.key().getKey(), false, 1.0, hooks));
        } catch (Throwable t) {
            held.restoreAfterFailure(player, plugin, "Magnetic Disc", t);
            if (primed) bind.restore(player);
            return;
        }
        if (primed) bind.startCooldown(player);
    }

    /** One throw: pulls every hit towards the thrower and, when primed, glues the enemies it hit together. */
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
                stick(owner, hit); // the live list: enemies hit after this one join the bind
            }
        }

        @Override
        public void onEnd(Player owner) {
            // nothing to clean up: a bind runs on its own task
        }
    }

    /** Passive: shoves the target towards the owner. */
    private void pull(Player owner, LivingEntity target) {
        Vector toOwner = owner.getLocation().toVector().subtract(target.getLocation().toVector());
        toOwner.setY(0);
        if (toOwner.lengthSquared() < 1.0E-4) return;
        Vector push = toOwner.normalize().multiply(PULL_STRENGTH).setY(PULL_LIFT);
        target.setVelocity(push);
        target.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, target.getLocation().add(0, 1, 0), 10, 0.3, 0.5, 0.3, 0.05);
    }

    /**
     * Keeps the enemies within {@link #MAX_GAP} blocks of each other for {@link #BIND_TICKS} ticks by drawing all of
     * them towards their common centre (there is no anchor); the list may still grow up to {@link #MAX_BOUND}.
     */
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

    /** Whether the entity can no longer be held by a bind: offline, dead, or in the spawn zone. */
    private static boolean unbound(LivingEntity entity) {
        return Targets.isGone(entity) || AbilityZone.contains(entity);
    }

    /** Pulls every enemy towards the group's centre until it is within {@link #MAX_RADIUS} of it, and draws the links. */
    private void gather(List<LivingEntity> group) {
        World world = group.get(0).getWorld();
        Vector centre = new Vector();
        int count = 0;
        for (LivingEntity entity : group) {
            if (!entity.getWorld().equals(world)) continue; // changed dimension: left behind until the bind drops it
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

    /** Draws a line of sparks from an enemy to the centre of the bind. */
    private static void link(World world, Vector from, Vector to, double distance) {
        int steps = Math.max(2, (int) Math.ceil(distance * 3));
        Vector delta = to.clone().subtract(from);
        for (int i = 0; i <= steps; i++) {
            Vector point = from.clone().add(delta.clone().multiply((double) i / steps));
            world.spawnParticle(Particle.ELECTRIC_SPARK, point.getX(), point.getY(), point.getZ(), 1, 0, 0, 0, 0);
        }
    }
}
