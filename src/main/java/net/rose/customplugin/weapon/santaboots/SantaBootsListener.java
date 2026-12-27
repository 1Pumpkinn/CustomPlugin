package net.rose.customplugin.weapon.santaboots;

import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.feature.limit.WeaponLimit;
import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Santa Boots: while they are worn (and not disabled by the weapon limit) the wearer leaves a small black trail of dust
 * on the ground. A player or mannequin that is an enemy of the wearer and walks on a patch of it gets Blindness for a
 * few seconds. The wearer is never affected by their own trail, no teammate of the wearer is, and nothing happens in the
 * spawn zone (see {@link Targets}).
 *
 * <p>The trail lives in memory only: a patch is a location and an expiry tick, and a wearer keeps at most
 * {@link SantaBoots#MAX_TRAIL_POINTS} of them (the oldest goes first). Nothing is placed in the world, so there is
 * nothing to clean up after a crash.
 */
public final class SantaBootsListener implements Listener {

    private static final int TICK_PERIOD = 4;
    /** The boots are slot 36 in a player's inventory. */
    private static final int BOOTS_SLOT = 36;
    /** A new patch is only left once the wearer has moved this far from the last one (in blocks). */
    private static final double SPACING = 0.9;
    /** How close, horizontally and vertically, an enemy has to be to a patch to be standing on it. */
    private static final double HIT_RADIUS = 0.9;
    private static final double HIT_HEIGHT = 1.2;
    private static final Particle.DustOptions DUST = new Particle.DustOptions(Color.fromRGB(10, 10, 10), 1.6f);

    private record Patch(Location location, long expiresAt) {
    }

    private final JavaPlugin plugin;
    private final SantaBoots boots;
    private final WeaponLimit limit;
    private final BukkitTask task;
    private final Map<UUID, Deque<Patch>> trails = new HashMap<>();
    private long tick;

    public SantaBootsListener(JavaPlugin plugin, SantaBoots boots, WeaponLimit limit) {
        this.plugin = plugin;
        this.boots = boots;
        this.limit = limit;
        this.task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::run, TICK_PERIOD, TICK_PERIOD);
    }

    /** Stops the task and forgets every trail. */
    public void shutdown() {
        task.cancel();
        trails.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        trails.remove(event.getPlayer().getUniqueId());
    }

    private boolean active(Player wearer) {
        return wearer.isOnline() && !wearer.isDead() && boots.isWorn(wearer)
                && !limit.disabledSlots(wearer).containsKey(BOOTS_SLOT)
                && !AbilityZone.contains(wearer);
    }

    private void run() {
        tick += TICK_PERIOD;
        for (Player wearer : new ArrayList<>(plugin.getServer().getOnlinePlayers())) {
            Deque<Patch> trail = trails.get(wearer.getUniqueId());
            if (active(wearer)) {
                if (trail == null) {
                    trail = new ArrayDeque<>();
                    trails.put(wearer.getUniqueId(), trail);
                }
                leavePatch(wearer, trail);
            }
            if (trail == null) continue;

            // Old patches go away; a wearer who took the boots off keeps the trail until it fades, then it is dropped.
            trail.removeIf(patch -> patch.expiresAt() <= tick);
            if (trail.isEmpty()) {
                if (!active(wearer)) trails.remove(wearer.getUniqueId());
                continue;
            }
            for (Patch patch : trail) show(patch);
            blind(wearer, trail);
        }
    }

    /** Adds a patch under the wearer's feet if they are on the ground and have moved on from the last one. */
    private void leavePatch(Player wearer, Deque<Patch> trail) {
        if (!wearer.isOnGround() || wearer.isFlying() || wearer.isGliding() || wearer.isInsideVehicle()) return;
        Location here = wearer.getLocation();
        Patch last = trail.peekLast();
        if (last != null && last.location().getWorld().equals(here.getWorld())
                && last.location().distanceSquared(here) < SPACING * SPACING) {
            return;
        }
        trail.addLast(new Patch(here.clone(), tick + SantaBoots.TRAIL_SECONDS * 20L));
        while (trail.size() > SantaBoots.MAX_TRAIL_POINTS) trail.removeFirst();
    }

    private void show(Patch patch) {
        Location at = patch.location().clone().add(0, 0.1, 0);
        at.getWorld().spawnParticle(Particle.DUST, at, 4, 0.3, 0.02, 0.3, 0, DUST);
    }

    /** Blinds every enemy of the wearer standing on one of their patches. */
    private void blind(Player wearer, Deque<Patch> trail) {
        PotionEffect blindness = new PotionEffect(PotionEffectType.DARKNESS, SantaBoots.DARKNESS_SECONDS * 20, 0, false, true, true);
        for (Iterator<Patch> it = trail.iterator(); it.hasNext(); ) {
            Location at = it.next().location();
            for (LivingEntity entity : at.getWorld().getNearbyLivingEntities(at, HIT_RADIUS, HIT_HEIGHT, HIT_RADIUS)) {
                if (!(entity instanceof Player) && !(entity instanceof Mannequin)) continue;
                if (!Targets.canTarget(wearer, entity)) continue;
                PotionEffect current = entity.getPotionEffect(PotionEffectType.BLINDNESS);
                // Never shorten a longer Blindness that comes from somewhere else; just keep ours topped up.
                if (current != null && current.getDuration() > blindness.getDuration()) continue;
                entity.addPotionEffect(blindness);
            }
        }
    }
}
