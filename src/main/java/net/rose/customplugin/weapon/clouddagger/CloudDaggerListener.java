package net.rose.customplugin.weapon.clouddagger;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.motion.Headroom;
import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * F: dash forward, gain Speed II on landing, no fall damage.
 * Sneak + F: wind burst that knocks back nearby targets without damage.
 */
public final class CloudDaggerListener extends AbilityListener<CloudDagger> {

    private static final String DASH_ID = "cloud_dagger_dash";
    private static final long DASH_COOLDOWN_MS = 30_000;
    private static final double DASH_FORWARD = 1.7;
    private static final double DASH_UP = 0.45;
    /** Open blocks needed above the head to dash. */
    static final int DASH_HEADROOM = 2;
    private static final int SPEED_TICKS = 5 * 20;
    /** Lets a dash that never left the ground count as landed (covers high ping). */
    private static final int GROUNDED_GRACE_TICKS = 20;
    private static final int DASH_TIMEOUT_TICKS = 10 * 20;
    /** Fall damage can arrive a few ticks after landing. */
    private static final long FALL_GRACE_TICKS = 5;

    private static final String BLAST_ID = "cloud_dagger_blast";
    private static final long BLAST_COOLDOWN_MS = 30_000;
    private static final double BLAST_RADIUS = 6.0;
    private static final double BLAST_STRENGTH = 1.8;
    private static final double BLAST_UP = 0.6;

    /** Active dashes, kept until the landing grace ends. */
    private final Map<UUID, BukkitRunnable> dashes = new HashMap<>();

    public CloudDaggerListener(WeaponContext context, CloudDagger weapon) {
        super(context, weapon);
    }

    @Override
    protected boolean hasSneakAbility() {
        return true;
    }

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (sneaking) blast(player);
        else dash(player);
    }

    private void dash(Player player) {
        if (player.isInsideVehicle() || player.isGliding()) return;
        if (onCooldown(player, DASH_ID)) return; // boss bar shows time left
        if (!Headroom.require(player, DASH_HEADROOM)) return; // keeps the cooldown
        startCooldown(player, DASH_ID, "Cloud Dash", DASH_COOLDOWN_MS);
        end(player);

        // Yaw only, so pitch doesn't affect dash distance.
        double yaw = Math.toRadians(player.getLocation().getYaw());
        Vector velocity = new Vector(-Math.sin(yaw) * DASH_FORWARD, DASH_UP, Math.cos(yaw) * DASH_FORWARD);
        player.setVelocity(velocity);

        World world = player.getWorld();
        world.spawnParticle(Particle.CLOUD, player.getLocation(), 25, 0.4, 0.1, 0.4, 0.05);
        world.playSound(player.getLocation(), Sound.ENTITY_BREEZE_JUMP, 1f, 1.2f);

        BukkitRunnable task = new BukkitRunnable() {
            int ticks;
            int landedAt;
            boolean airborne;

            @Override
            @SuppressWarnings("deprecation") // client-reported isOnGround is fine here
            public void run() {
                ticks++;
                if (!player.isOnline() || player.isDead() || player.getWorld() != world
                        || player.isInsideVehicle() || player.isGliding() || AbilityZone.contains(player)
                        || ticks > DASH_TIMEOUT_TICKS) {
                    end(player);
                    return;
                }
                player.setFallDistance(0f);
                if (landedAt > 0) {
                    if (ticks - landedAt >= FALL_GRACE_TICKS) end(player);
                    return;
                }

                world.spawnParticle(Particle.CLOUD, player.getLocation(), 4, 0.2, 0.1, 0.2, 0.01);
                boolean grounded = player.isOnGround() || player.isInWater() || player.isClimbing();
                if (!grounded) airborne = true;
                else if (ticks > 2 && (airborne || ticks >= GROUNDED_GRACE_TICKS)) {
                    landedAt = ticks;
                    land(player);
                }
            }
        };
        dashes.put(player.getUniqueId(), task);
        task.runTaskTimer(plugin, 1L, 1L);
    }

    private void land(Player player) {
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, SPEED_TICKS, 1));
        player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 30, 0.6, 0.1, 0.6, 0.08);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_BREEZE_LAND, 1f, 1.2f);
    }

    /** Cooldown applies even on a miss, so it can't be used to find hidden players. */
    private void blast(Player player) {
        if (onCooldown(player, BLAST_ID)) return;
        startCooldown(player, BLAST_ID, "Gale Burst", BLAST_COOLDOWN_MS);

        Location centre = player.getLocation();
        for (LivingEntity target : centre.getNearbyLivingEntities(BLAST_RADIUS)) {
            if (target.equals(player) || !Targets.canTarget(player, target)) continue;
            Vector away = target.getLocation().toVector().subtract(centre.toVector());
            if (away.lengthSquared() > BLAST_RADIUS * BLAST_RADIUS) continue; // the search is a box
            away.setY(0);
            // Overlapping the caster: push where they face.
            if (away.lengthSquared() < 0.0001) away = centre.getDirection().setY(0);
            if (away.lengthSquared() < 0.0001) away = new Vector(1, 0, 0);
            target.setVelocity(away.normalize().multiply(BLAST_STRENGTH).setY(BLAST_UP));
        }

        World world = player.getWorld();
        Location chest = centre.clone().add(0, 1, 0);
        world.spawnParticle(Particle.CLOUD, chest, 80, 0.3, 0.3, 0.3, 0.45);
        world.playSound(chest, Sound.ENTITY_BREEZE_WIND_BURST, 1.2f, 0.9f);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFall(EntityDamageEvent event) {
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL
                && event.getEntity() instanceof Player player && dashes.containsKey(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    private void end(Player player) {
        BukkitRunnable task = dashes.remove(player.getUniqueId());
        if (task != null) task.cancel();
    }

    /** Called on plugin disable. */
    public void endAll() {
        dashes.values().forEach(BukkitRunnable::cancel);
        dashes.clear();
    }

    @Override
    protected void onPlayerDeath(Player player) {
        end(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        end(player);
    }
}
