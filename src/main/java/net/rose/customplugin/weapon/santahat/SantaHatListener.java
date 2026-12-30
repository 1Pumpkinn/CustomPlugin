package net.rose.customplugin.weapon.santahat;

import net.rose.customplugin.api.glow.GlowSource;
import net.rose.customplugin.api.glow.GlowTeams;
import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.feature.limit.WeaponLimit;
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
 * Makes crouchers within {@link SantaHat#RADIUS} blocks glow red ({@link GlowTeams} handles color). The glow is
 * short and refreshed, so it never sticks and never cuts a longer one.
 */
public final class SantaHatListener implements Listener {

    private static final int SCAN_TICKS = 5;
    /** Just over two scans. */
    private static final int GLOW_TICKS = SCAN_TICKS * 2 + 2;
    private static final int HELMET_SLOT = 39;

    private final JavaPlugin plugin;
    private final SantaHat hat;
    private final WeaponLimit limit;
    private final GlowTeams glowTeams;
    private final BukkitTask scanTask;

    public SantaHatListener(JavaPlugin plugin, SantaHat hat, WeaponLimit limit, GlowTeams glowTeams) {
        this.plugin = plugin;
        this.hat = hat;
        this.limit = limit;
        this.glowTeams = glowTeams;

        this.scanTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::glowCrouchingNearWearers, SCAN_TICKS, SCAN_TICKS);
    }

    /** Stops the scan; glow expires on its own. */
    public void shutdown() {
        scanTask.cancel();
    }

    private boolean isHatActive(Player wearer) {
        return !wearer.isDead() && hat.isWorn(wearer) && !limit.disabledSlots(wearer).containsKey(HELMET_SLOT);
    }

    private void glowCrouchingNearWearers() {
        Map<UUID, LivingEntity> crouching = new HashMap<>();
        double radiusSquared = (double) SantaHat.RADIUS * SantaHat.RADIUS;
        for (Player wearer : plugin.getServer().getOnlinePlayers()) {
            if (!isHatActive(wearer)) continue;
            for (Player other : wearer.getWorld().getNearbyPlayers(wearer.getLocation(), SantaHat.RADIUS)) {
                if (!other.isSneaking() || !Targets.canTargetPlayer(wearer, other)) continue;
                if (other.getLocation().distanceSquared(wearer.getLocation()) > radiusSquared) continue;
                crouching.put(other.getUniqueId(), other);
            }
            // mannequins crouch by pose
            for (Mannequin mannequin : wearer.getWorld().getNearbyEntitiesByType(Mannequin.class, wearer.getLocation(), SantaHat.RADIUS)) {
                if (mannequin.getPose() != Pose.SNEAKING || !Targets.canTarget(wearer, mannequin)) continue;
                if (mannequin.getLocation().distanceSquared(wearer.getLocation()) > radiusSquared) continue;
                crouching.put(mannequin.getUniqueId(), mannequin);
            }
        }

        // others just expire
        for (LivingEntity entity : crouching.values()) {
            glowTeams.showGlow(entity, GlowSource.SANTA_HAT, GLOW_TICKS);
        }
    }
}
