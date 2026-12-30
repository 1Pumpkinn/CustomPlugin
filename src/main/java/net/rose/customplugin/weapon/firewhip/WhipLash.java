package net.rose.customplugin.weapon.firewhip;

import net.rose.customplugin.api.damage.DeathMessages;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.target.Targets;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * Instant line of fire to where the player looks (stops at blocks), dealing true damage that scales with
 * distance, from {@link #MIN_DAMAGE_FRACTION} up to full at {@link #FULL_DAMAGE_DISTANCE}.
 */
public final class WhipLash {

    public static final double RANGE = 18.0;
    public static final double DAMAGE = 4.0;            // 2 hearts max
    /** Damage fraction at point blank (0.25 = half a heart). */
    public static final double MIN_DAMAGE_FRACTION = 0.25;
    /** Distance for full damage. */
    public static final double FULL_DAMAGE_DISTANCE = 13.5;

    private static final double HIT_MARGIN = 0.3;       // extra hit width
    private static final double PARTICLE_STEP = 0.4;

    private static final Particle.DustOptions ORANGE_DUST = new Particle.DustOptions(Color.fromRGB(255, 110, 20), 1.2f);
    private static final Particle.DustOptions YELLOW_DUST = new Particle.DustOptions(Color.fromRGB(255, 210, 60), 0.9f);

    private final DeathMessages deaths;
    private final String weaponKey;

    public WhipLash(DeathMessages deaths, String weaponKey) {
        this.deaths = deaths;
        this.weaponKey = weaponKey;
    }

    public void crack(Player player) {
        Location eye = player.getEyeLocation();
        World world = eye.getWorld();
        Vector origin = eye.toVector();
        Vector direction = eye.getDirection().normalize();

        RayTraceResult blockHit = world.rayTraceBlocks(eye, direction, RANGE, FluidCollisionMode.NEVER, true);
        double length = blockHit == null ? RANGE : Math.max(1.0, blockHit.getHitPosition().distance(origin));
        Location end = eye.clone().add(direction.clone().multiply(length));

        world.playSound(eye, Sound.ENTITY_BLAZE_SHOOT, SoundCategory.PLAYERS, 1.0f, 1.5f);
        world.playSound(eye, Sound.ITEM_FIRECHARGE_USE, SoundCategory.PLAYERS, 1.0f, 1.2f);

        drawLine(world, origin, direction, length);
        world.spawnParticle(Particle.FLAME, end, 12, 0.2, 0.2, 0.2, 0.05);

        damageTargets(player, world, origin, direction, length, eye, end);
    }

    /** The damage at this distance from the player: less near the start of the whip, the full amount near its end. */
    static double damageAt(double distance) {
        double progress = Math.min(1.0, Math.max(0.0, distance / FULL_DAMAGE_DISTANCE));
        return DAMAGE * (MIN_DAMAGE_FRACTION + (1.0 - MIN_DAMAGE_FRACTION) * progress);
    }

    private void drawLine(World world, Vector origin, Vector direction, double length) {
        // perpendicular axes for the wave
        Vector right = direction.clone().crossProduct(new Vector(0, 1, 0));
        if (right.lengthSquared() < 1.0E-4) right = new Vector(1, 0, 0); // looking straight up or down
        right.normalize();
        Vector up = right.clone().crossProduct(direction).normalize();

        int index = 0;
        for (double d = 0.5; d <= length; d += PARTICLE_STEP, index++) {
            double amplitude = Math.min(0.28, 0.06 + d * 0.015);
            double phase = d * 2.4;
            Vector point = origin.clone()
                    .add(direction.clone().multiply(d))
                    .add(right.clone().multiply(Math.cos(phase) * amplitude))
                    .add(up.clone().multiply(Math.sin(phase) * amplitude));
            if (d < 3.0) point.add(new Vector(0, -0.35 * (1.0 - d / 3.0), 0)); // start at the hand, not the eyes

            Location at = point.toLocation(world);
            world.spawnParticle(Particle.FLAME, at, 1, 0, 0, 0, 0.0);
            world.spawnParticle(Particle.DUST, at, 1, 0.03, 0.03, 0.03, 0.0, index % 2 == 0 ? ORANGE_DUST : YELLOW_DUST);
        }
    }

    private void damageTargets(Player player, World world, Vector origin, Vector direction, double length,
                               Location eye, Location end) {
        BoundingBox sweep = BoundingBox.of(eye, end).expand(HIT_MARGIN + 1.0);
        for (Entity entity : world.getNearbyEntities(sweep, e -> Targets.canTarget(player, e))) {
            if (!(entity instanceof LivingEntity victim)) continue;
            RayTraceResult line = victim.getBoundingBox().expand(HIT_MARGIN).rayTrace(origin, direction, length);
            if (line == null) continue;

            double damage = damageAt(line.getHitPosition().distance(origin));
            deaths.mark(victim, player, weaponKey);
            boolean hit = TrueDamage.of(damage)
                    .attacker(player)
                    .type(DamageType.MAGIC)
                    .blockableByShield(direction.clone())
                    .apply(victim);
            if (!hit) continue;

            Location at = victim.getLocation().add(0, victim.getHeight() / 2.0, 0);
            world.spawnParticle(Particle.FLAME, at, 14, 0.25, 0.3, 0.25, 0.04);
            world.playSound(at, Sound.ENTITY_GENERIC_BURN, SoundCategory.PLAYERS, 0.8f, 1.3f);
        }
    }
}
