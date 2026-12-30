package net.rose.customplugin.api.target;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.Comparator;

/** Shared targeting. */
public final class Aim {

    private Aim() {
    }

    /** First valid target on a line, blocked by walls. {@code raySize} widens it. Null if none. */
    public static LivingEntity firstTarget(Player caster, Location from, Vector direction, double range, double raySize) {
        World world = from.getWorld();
        RayTraceResult blocks = world.rayTraceBlocks(from, direction, range, FluidCollisionMode.NEVER, true);
        double reach = blocks == null ? range : blocks.getHitPosition().distance(from.toVector());

        RayTraceResult hit = world.rayTraceEntities(from, direction, reach, raySize, e -> Targets.canTarget(caster, e));
        return hit != null && hit.getHitEntity() instanceof LivingEntity target ? target : null;
    }

    /** First target on the crosshair. */
    public static LivingEntity crosshairTarget(Player player, double range, double raySize) {
        Location eye = player.getEyeLocation();
        return firstTarget(player, eye, eye.getDirection(), range, raySize);
    }

    /** Crosshair target, else the nearest visible one in a cone. */
    public static LivingEntity crosshairTargetOrNear(Player player, double range, double raySize, double coneDegrees) {
        LivingEntity direct = crosshairTarget(player, range, raySize);
        if (direct != null) return direct;

        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection();
        double minDot = Math.cos(Math.toRadians(coneDegrees));
        return player.getWorld().getNearbyLivingEntities(eye, range).stream()
                .filter(e -> Targets.canTarget(player, e))
                .filter(e -> {
                    double length = toCentre(eye, e).length();
                    return length > 0.1 && length <= range && dot(eye, direction, e) >= minDot;
                })
                .filter(player::hasLineOfSight)
                .min(Comparator.comparingDouble(e -> -dot(eye, direction, e)))
                .orElse(null);
    }

    private static Vector toCentre(Location eye, LivingEntity entity) {
        return entity.getLocation().add(0, entity.getHeight() * 0.5, 0).toVector().subtract(eye.toVector());
    }

    private static double dot(Location eye, Vector direction, LivingEntity entity) {
        return toCentre(eye, entity).normalize().dot(direction);
    }
}
