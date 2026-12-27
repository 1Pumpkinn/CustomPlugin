package net.rose.customplugin.feature.warp;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/**
 * Holds a warping player in place: any move that changes their position is cancelled (turning the head is still
 * allowed). The warp is cancelled when they take damage, get teleported by something else, die or leave.
 */
public final class WarpListener implements Listener {

    private final WarpManager warps;

    public WarpListener(WarpManager warps) {
        this.warps = warps;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (!warps.isWarping(player)) return;
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) return;
        if (from.getX() == to.getX() && from.getY() == to.getY() && from.getZ() == to.getZ()) return;

        // Put them back where they were, but keep where they are looking.
        Location stay = from.clone();
        stay.setYaw(to.getYaw());
        stay.setPitch(to.getPitch());
        event.setTo(stay);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && warps.isWarping(player) && event.getFinalDamage() > 0) {
            warps.cancel(player, "you took damage");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        if (warps.isWarping(player) && !warps.isArriving(player)) {
            warps.cancel(player, "you were teleported");
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        warps.forget(event.getEntity());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        warps.forget(event.getPlayer());
    }
}
