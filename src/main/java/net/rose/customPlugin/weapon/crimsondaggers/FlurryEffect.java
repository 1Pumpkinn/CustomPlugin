package net.rose.customPlugin.weapon.crimsondaggers;

import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Aim;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The barrage: ten quick slashes, one every two ticks. Every slash picks its own target in front of the player (so a
 * target that sidesteps is lost, and a new one can be found), alternating left and right blade.
 */
public final class FlurryEffect {

    private static final int SLASHES = 10;
    private static final int TICKS_BETWEEN = 2;
    private static final double DAMAGE = 0.5;      // a quarter heart per slash, 2.5 hearts if all ten land
    private static final double RANGE = 3.5;
    private static final double RAY_SIZE = 0.6;
    private static final double CONE_DEGREES = 50.0;

    private final JavaPlugin plugin;
    private final DeathMessages deaths;
    private final CrimsonDaggers weapon;
    private final Map<UUID, BukkitRunnable> running = new HashMap<>();

    public FlurryEffect(JavaPlugin plugin, DeathMessages deaths, CrimsonDaggers weapon) {
        this.plugin = plugin;
        this.deaths = deaths;
        this.weapon = weapon;
    }

    /** Whether someone is in front of the player right now; the flurry only starts (and costs a cooldown) if so. */
    public boolean hasTarget(Player player) {
        return Aim.crosshairTargetOrNear(player, RANGE, RAY_SIZE, CONE_DEGREES) != null;
    }

    public void start(Player player) {
        cancel(player);
        UUID id = player.getUniqueId();

        BukkitRunnable task = new BukkitRunnable() {
            private int slash = 0;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead()
                        || !weapon.isWeapon(player.getInventory().getItemInMainHand())
                        || slash >= SLASHES) {
                    FlurryEffect.this.cancel(player); // not BukkitRunnable.cancel(): that one takes no player
                    return;
                }
                slash(player, slash++);
            }
        };
        running.put(id, task);
        task.runTaskTimer(plugin, 0L, TICKS_BETWEEN);
    }

    private void slash(Player player, int index) {
        player.swingMainHand();

        Location eye = player.getEyeLocation();
        Vector look = eye.getDirection();
        // Alternate the two blades: the slash particles sit slightly to the left, then to the right of the crosshair.
        Vector side = look.clone().crossProduct(new Vector(0, 1, 0));
        if (side.lengthSquared() < 1.0e-6) side = new Vector(1, 0, 0);
        side.normalize().multiply(index % 2 == 0 ? -0.35 : 0.35);
        Location sweepAt = eye.clone().add(look.clone().multiply(1.6)).add(side).subtract(0, 0.3, 0);

        player.getWorld().spawnParticle(Particle.SWEEP_ATTACK, sweepAt, 1, 0, 0, 0, 0);
        player.getWorld().playSound(eye, Sound.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 0.6f, 1.6f + 0.1f * (index % 3));

        LivingEntity victim = Aim.crosshairTargetOrNear(player, RANGE, RAY_SIZE, CONE_DEGREES);
        if (victim == null || Targets.isGone(victim)) return;

        deaths.mark(victim, player, weapon.key().getKey());
        if (!TrueDamage.of(DAMAGE).attacker(player).type(DamageType.PLAYER_ATTACK).apply(victim)) return;

        if (!victim.isDead()) {
            // Ten knockbacks in a second would fling the target out of reach: hold them in place for the barrage.
            Vector velocity = victim.getVelocity();
            victim.setVelocity(new Vector(0, Math.min(velocity.getY(), 0.0), 0));
        }
        Location hitAt = victim.getLocation().add(0, victim.getHeight() * 0.6, 0);
        victim.getWorld().spawnParticle(Particle.CRIT, hitAt, 6, 0.25, 0.3, 0.25, 0.2);
    }

    private void cancel(Player player) {
        BukkitRunnable task = running.remove(player.getUniqueId());
        if (task != null) task.cancel();
    }

    /** The player left, died or dropped the daggers: stop their barrage. */
    public void forget(Player player) {
        cancel(player);
    }

    public void removeAll() {
        for (BukkitRunnable task : running.values()) task.cancel();
        running.clear();
    }
}
