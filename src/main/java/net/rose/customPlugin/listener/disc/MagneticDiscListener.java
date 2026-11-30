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
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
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
 *   <li>F primes the next throw: if it hits two enemies (one on the way out, one on the way back) they are stuck
 *       together, kept within a block of each other, for a few seconds.</li>
 * </ul>
 */
public final class MagneticDiscListener extends AbilityListener<MagneticDisc> {

    private static final long BIND_COOLDOWN_MS = 20_000;
    private static final int BIND_TICKS = 60;
    private static final double MAX_GAP = 1.0;
    private static final double MAX_BIND_PULL = 0.5;
    private static final double PULL_STRENGTH = 0.9;
    private static final double PULL_LIFT = 0.25;

    private final DeathMessages deaths;
    private final PrimedAbility bind;
    private final DiscFlights flights = new DiscFlights();
    private final Set<BukkitTask> bindTasks = new HashSet<>();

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
            if (!primed || bound || hit.contains(target)) return;
            hit.add(target);
            if (hit.size() >= 2) {
                bound = true;
                stick(owner, new ArrayList<>(hit));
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

    /** Keeps the enemies within {@link #MAX_GAP} blocks of the first one for {@link #BIND_TICKS} ticks. */
    private void stick(Player owner, List<LivingEntity> group) {
        owner.getWorld().playSound(group.get(0).getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 1f, 1.5f);
        BukkitTask[] self = new BukkitTask[1];
        self[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, new Runnable() {
            private int ticks = 0;

            @Override
            public void run() {
                boolean over = ticks++ >= BIND_TICKS;
                for (LivingEntity entity : group) {
                    if (Targets.isGone(entity) || AbilityZone.contains(entity)) over = true;
                }
                if (over) {
                    self[0].cancel();
                    bindTasks.remove(self[0]);
                    return;
                }

                LivingEntity anchor = group.get(0);
                for (int i = 1; i < group.size(); i++) {
                    tether(anchor, group.get(i));
                }
            }
        }, 1L, 1L);
        bindTasks.add(self[0]);
    }

    /** Pulls two entities towards each other until they are within the gap, and draws the link. */
    private void tether(LivingEntity a, LivingEntity b) {
        Location from = a.getLocation().add(0, a.getHeight() * 0.5, 0);
        Location to = b.getLocation().add(0, b.getHeight() * 0.5, 0);
        if (!from.getWorld().equals(to.getWorld())) return;

        Vector delta = to.toVector().subtract(from.toVector());
        double distance = delta.length();
        if (distance > MAX_GAP) {
            double pull = Math.min(MAX_BIND_PULL, (distance - MAX_GAP) * 0.4);
            Vector direction = delta.clone().multiply(1.0 / distance);
            Vector toB = direction.clone().multiply(-pull);
            Vector toA = direction.clone().multiply(pull);
            a.setVelocity(new Vector(toA.getX(), a.getVelocity().getY() + toA.getY() * 0.5, toA.getZ()));
            b.setVelocity(new Vector(toB.getX(), b.getVelocity().getY() + toB.getY() * 0.5, toB.getZ()));
        }

        int steps = Math.max(2, (int) Math.ceil(distance * 3));
        for (int i = 0; i <= steps; i++) {
            Vector point = from.toVector().add(delta.clone().multiply((double) i / steps));
            from.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, point.getX(), point.getY(), point.getZ(), 1, 0, 0, 0, 0);
        }
    }
}
