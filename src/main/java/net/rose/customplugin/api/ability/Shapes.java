package net.rose.customplugin.api.ability;

import org.bukkit.Location;
import org.bukkit.Particle;

/** Particle shapes. */
public final class Shapes {

    private Shapes() {
    }

    /** A flat ring of {@code points} particles, {@code height} above the centre. */
    public static void ring(Location centre, double radius, double height, int points, Particle particle) {
        ring(centre, radius, height, points, particle, null);
    }

    /** For particles that take data, such as the colour of {@link Particle#DUST}. */
    public static <T> void ring(Location centre, double radius, double height, int points, Particle particle, T data) {
        for (int i = 0; i < points; i++) {
            double angle = Math.PI * 2 * i / points;
            Location at = centre.clone().add(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
            centre.getWorld().spawnParticle(particle, at, 1, 0, 0, 0, 0, data);
        }
    }
}
