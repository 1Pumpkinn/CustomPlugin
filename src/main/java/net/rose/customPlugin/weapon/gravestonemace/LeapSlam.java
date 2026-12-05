package net.rose.customPlugin.weapon.gravestonemace;

import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Gravestone Mace's second ability: the player leaps into the air, then slams straight down. Where they land,
 * every valid target nearby takes true damage and every player is rooted for {@link #ROOT_TICKS}. The caster takes
 * no fall damage from it.
 */
public final class LeapSlam {

    public static final int ROOT_TICKS = 2 * 20;

    private static final double LEAP_LIFT = 1.3;
    private static final double LEAP_FORWARD = 0.35;
    private static final double SLAM_SPEED = 2.0;
    private static final int MIN_RISE_TICKS = 4;
    private static final int MAX_RISE_TICKS = 20;
    private static final int MAX_TICKS = 80;
    private static final double RADIUS = 4.0;
    private static final double REACH_UP_DOWN = 2.5;
    private static final double DAMAGE = 4.0;

    private final JavaPlugin plugin;
    private final DeathMessages deaths;
    private final RootEffect roots;
    private final String deathKey;
    private final Map<UUID, BukkitRunnable> active = new HashMap<>();

    public LeapSlam(JavaPlugin plugin, DeathMessages deaths, RootEffect roots, String deathKey) {
        this.plugin = plugin;
        this.deaths = deaths;
        this.roots = roots;
        this.deathKey = deathKey;
    }

    public boolean isActive(Player player) {
        return active.containsKey(player.getUniqueId());
    }

    public void start(Player player) {
        Vector flat = player.getLocation().getDirection().setY(0);
        if (flat.lengthSquared() < 1.0E-4) flat = new Vector(0, 0, 0);
        else flat.normalize().multiply(LEAP_FORWARD);
        player.setVelocity(flat.setY(LEAP_LIFT));
        player.setFallDistance(0f);

        World world = player.getWorld();
        world.playSound(player.getLocation(), Sound.ENTITY_IRON_GOLEM_ATTACK, 1f, 0.6f);
        world.spawnParticle(Particle.CLOUD, player.getLocation(), 12, 0.3, 0.1, 0.3, 0.05);

        BukkitRunnable task = new BukkitRunnable() {
            private int ticks = 0;
            private boolean slamming = false;

            @Override
            public void run() {
                if (Targets.isGone(player) || !player.getWorld().equals(world)) {
                    finish();
                    return;
                }
                ticks++;
                player.setFallDistance(0f);

                if (!slamming) {
                    boolean peaked = ticks >= MIN_RISE_TICKS && player.getVelocity().getY() <= 0.05;
                    if (!peaked && ticks < MAX_RISE_TICKS) return;
                    slamming = true;
                    world.playSound(player.getLocation(), Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1f, 0.5f);
                }

                if (ticks > MIN_RISE_TICKS && landed(player)) {
                    impact(player);
                    finish();
                    return;
                }
                if (ticks >= MAX_TICKS || player.isInWater()) {
                    finish();
                    return;
                }

                player.setVelocity(new Vector(0, -SLAM_SPEED, 0));
                world.spawnParticle(Particle.CLOUD, player.getLocation(), 2, 0.2, 0.2, 0.2, 0.01);
            }

            private void finish() {
                active.remove(player.getUniqueId());
                cancel();
            }
        };
        active.put(player.getUniqueId(), task);
        task.runTaskTimer(plugin, 1L, 1L);
    }

    public void cancel(Player player) {
        BukkitRunnable task = active.remove(player.getUniqueId());
        if (task != null) task.cancel();
    }

    public void cancelAll() {
        for (BukkitRunnable task : active.values()) task.cancel();
        active.clear();
    }

    private static boolean landed(Player player) {
        return player.isOnGround()
                || player.getLocation().clone().subtract(0, 0.25, 0).getBlock().getType().isSolid();
    }

    private void impact(Player owner) {
        World world = owner.getWorld();
        Location at = owner.getLocation();
        owner.setFallDistance(0f);
        owner.setVelocity(new Vector(0, 0, 0));

        world.playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.7f);
        world.playSound(at, Sound.BLOCK_ANVIL_LAND, 0.8f, 0.6f);
        world.spawnParticle(Particle.EXPLOSION, at, 1);
        world.spawnParticle(Particle.BLOCK, at.clone().add(0, 0.2, 0), 80, 2.0, 0.15, 2.0, 0.1,
                Material.DEEPSLATE.createBlockData());

        for (Entity entity : world.getNearbyEntities(at, RADIUS, REACH_UP_DOWN, RADIUS)) {
            if (!Targets.isValidTarget(owner, entity)) continue;
            LivingEntity target = (LivingEntity) entity;

            deaths.mark(target, owner, deathKey);
            TrueDamage.apply(target, DAMAGE, owner);
            if (Targets.isGone(target)) continue;
            if (target instanceof Player victim) roots.root(victim, ROOT_TICKS);
        }
    }
}
