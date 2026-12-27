package net.rose.customplugin.feature.spawn;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Custom weapon abilities and passives are off in the spawn zone ({@link SpawnZone}): a caster standing in it can't
 * use them, and nobody standing in it can be affected by them, whoever is casting from outside (arrows, discs,
 * abilities, passives...). Most abilities choose their victims through {@link Targets}, which asks this class, and
 * all ability damage goes through {@link TrueDamage}, which asks it too.
 *
 * <p>Turn it off with combat.spawn-zone.disable-abilities: false in config.yml.
 */
public final class AbilityZone {

    private static JavaPlugin plugin;
    private static SpawnZone zone;

    private AbilityZone() {
    }

    /** Called once from onEnable, when the spawn zone exists. */
    public static void init(JavaPlugin owner, SpawnZone spawnZone) {
        plugin = owner;
        zone = spawnZone;
    }

    /** Called from onDisable. */
    public static void shutdown() {
        plugin = null;
        zone = null;
    }

    private static boolean active() {
        return plugin != null && zone != null && zone.isDefined()
                && plugin.getConfig().getBoolean("combat.spawn-zone.disable-abilities", true);
    }

    /** True if the location is inside the spawn zone and abilities are disabled there. */
    public static boolean contains(Location location) {
        return location != null && active() && zone.contains(location);
    }

    /** True if the entity is standing in the spawn zone and abilities are disabled there. */
    public static boolean contains(Entity entity) {
        return entity != null && contains(entity.getLocation());
    }

    /** True if an ability between these two must do nothing: the caster or the victim is in the spawn zone. */
    public static boolean blocks(Entity caster, Entity victim) {
        return contains(caster) || contains(victim);
    }
}
