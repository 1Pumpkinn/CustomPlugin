package net.rose.customplugin.api.ability;

import net.rose.customplugin.api.target.Targets;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.List;

/** Area abilities: who is in range, and pushing them away. */
public final class Area {

    private Area() {
    }

    /**
     * Everything the caster may hit ({@link Targets#canTarget}) in a box around the centre. The box has corners: check
     * the distance too if the area should be round.
     */
    public static List<LivingEntity> targets(Player caster, Location centre, double x, double y, double z) {
        return centre.getNearbyLivingEntities(x, y, z).stream()
                .filter(entity -> Targets.canTarget(caster, entity))
                .toList();
    }

    /** Like above, reaching {@code radius} in every direction. */
    public static List<LivingEntity> targets(Player caster, Location centre, double radius) {
        return targets(caster, centre, radius, radius, radius);
    }

    /**
     * Launches the target away from the centre, flat, at {@code strength}, and upwards at {@code up}. A target standing
     * on the centre goes the way the centre is facing.
     */
    public static void push(LivingEntity target, Location centre, double strength, double up) {
        Vector away = target.getLocation().toVector().subtract(centre.toVector()).setY(0);
        if (away.lengthSquared() < 0.0001) away = centre.getDirection().setY(0);
        if (away.lengthSquared() < 0.0001) away = new Vector(1, 0, 0);
        target.setVelocity(away.normalize().multiply(strength).setY(up));
    }
}
