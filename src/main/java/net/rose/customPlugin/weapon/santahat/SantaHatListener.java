package net.rose.customPlugin.weapon.santahat;

import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.api.glow.GlowTeams;
import net.rose.customPlugin.api.target.Targets;
import net.rose.customPlugin.limit.WeaponLimit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Santa Hat: while it is worn (and not disabled by the weapon limit), every player and every mannequin that is
 * crouching within {@link SantaHat#RADIUS} blocks of the wearer glows red, outline and all, through walls, for as long
 * as they crouch.
 *
 * <p>Glowing is the vanilla effect; the red color comes from {@link GlowTeams}, which keeps the scoreboard teams for
 * every glowing weapon so their colors never fight. The effect is refreshed every few ticks for a short time, so it
 * can never be left on someone. A longer Glowing that comes from somewhere else (the Hunter's Bow) is never cut short.
 */
public final class SantaHatListener implements Listener {

    private static final int SCAN_TICKS = 5;
    /** Just over two scans, so the glow ends right after the player stops crouching even if the scan stops. */
    private static final int GLOW_TICKS = SCAN_TICKS * 2 + 2;
    private static final int HELMET_SLOT = 39;

    private final JavaPlugin plugin;
    private final SantaHat hat;
    private final WeaponLimit limit;
    private final GlowTeams glow;
    private final BukkitTask scan;

    public SantaHatListener(JavaPlugin plugin, SantaHat hat, WeaponLimit limit) {
        this.plugin = plugin;
        this.hat = hat;
        this.limit = limit;
        this.glow = GlowTeams.get(plugin);

        this.scan = plugin.getServer().getScheduler().runTaskTimer(plugin, this::scan, SCAN_TICKS, SCAN_TICKS);
    }

    /** Stops the scan. The glow itself runs out on its own and the shared glow teams are removed with the plugin. */
    public void shutdown() {
        scan.cancel();
    }

    private boolean active(Player wearer) {
        return !wearer.isDead() && hat.isWorn(wearer) && !limit.disabledSlots(wearer).containsKey(HELMET_SLOT);
    }

    private void scan() {
        Map<UUID, LivingEntity> crouching = new HashMap<>();
        double radiusSquared = (double) SantaHat.RADIUS * SantaHat.RADIUS;
        for (Player wearer : plugin.getServer().getOnlinePlayers()) {
            if (!active(wearer)) continue;
            for (Player other : wearer.getWorld().getNearbyPlayers(wearer.getLocation(), SantaHat.RADIUS)) {
                if (!other.isSneaking() || !Targets.isValidPlayer(wearer, other)) continue;
                if (other.getLocation().distanceSquared(wearer.getLocation()) > radiusSquared) continue;
                crouching.put(other.getUniqueId(), other);
            }
            // A mannequin crouches by being posed that way (it has no sneak key).
            for (Mannequin mannequin : wearer.getWorld().getNearbyEntitiesByType(Mannequin.class, wearer.getLocation(), SantaHat.RADIUS)) {
                if (mannequin.getPose() != Pose.SNEAKING || !Targets.isValidTarget(wearer, mannequin)) continue;
                if (mannequin.getLocation().distanceSquared(wearer.getLocation()) > radiusSquared) continue;
                crouching.put(mannequin.getUniqueId(), mannequin);
            }
        }

        // Anyone who stopped crouching simply is not refreshed: the glow is only a few ticks long.
        for (LivingEntity entity : crouching.values()) {
            glow.glow(entity, NamedTextColor.RED, GlowTeams.PRIORITY_SANTA, GLOW_TICKS);
        }
    }
}
