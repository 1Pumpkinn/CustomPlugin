package net.rose.customPlugin.listener.player;

import io.papermc.paper.entity.TeleportFlag;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.util.SpawnZone;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The "no combat entry" flag on the spawn zone ({@link SpawnZone}). A player in combat can't get into it, however
 * they try:
 * <ul>
 *   <li>walking, sprinting, falling, elytra, riptide, wind charges, mace launches, knockback and chain pulls
 *       (every movement that carries them across the border is undone);</li>
 *   <li>teleports: ender pearls, chorus fruit, portals, commands and other plugins;</li>
 *   <li>boats, minecarts, horses and every other mount (the mount is put back where it last was outside).</li>
 * </ul>
 * Players already inside the zone when combat starts can leave freely. Players with
 * {@link CombatListener#BYPASS_PERMISSION} are never in combat, so they are never blocked.
 */
public final class SpawnZoneListener implements Listener {

    private static final long MESSAGE_INTERVAL_MS = 1500;

    private final JavaPlugin plugin;
    private final SpawnZone zone;
    private final CombatListener combat;
    private final BukkitTask mountTask;
    /** Rider -> where their mount last was outside the zone. */
    private final Map<UUID, Location> lastOutside = new HashMap<>();
    private final Map<UUID, Long> lastMessage = new HashMap<>();

    public SpawnZoneListener(JavaPlugin plugin, SpawnZone zone, CombatListener combat) {
        this.plugin = plugin;
        this.zone = zone;
        this.combat = combat;
        this.mountTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::checkMounts, 1L, 1L);
    }

    public void shutdown() {
        mountTask.cancel();
        lastOutside.clear();
        lastMessage.clear();
    }

    private boolean active() {
        return zone.isDefined() && plugin.getConfig().getBoolean("combat.spawn-zone.enabled", true);
    }

    private boolean blocked(Player player) {
        return combat.isInCombat(player);
    }

    private void warn(Player player) {
        long now = System.currentTimeMillis();
        Long last = lastMessage.get(player.getUniqueId());
        if (last != null && now - last < MESSAGE_INTERVAL_MS) return;
        lastMessage.put(player.getUniqueId(), now);

        String text = plugin.getConfig().getString("combat.spawn-zone.message", "You can't enter spawn while in combat.");
        player.sendActionBar(Component.text(text, NamedTextColor.RED));
    }

    // ---- walking, flying, launches, knockback ------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedPosition() || !active()) return;

        Location from = event.getFrom();
        Location to = event.getTo();
        if (!zone.contains(to) || zone.contains(from)) return;

        Player player = event.getPlayer();
        if (!blocked(player)) return;

        // Put them back where they were, keeping where they look, and bounce them off the border.
        Location back = from.clone();
        back.setYaw(to.getYaw());
        back.setPitch(to.getPitch());
        event.setTo(back);

        Vector velocity = player.getVelocity();
        Vector away = new Vector(from.getX() - to.getX(), 0, from.getZ() - to.getZ());
        if (away.lengthSquared() > 1.0E-6) {
            away.normalize().multiply(0.25);
            player.setVelocity(new Vector(away.getX(), Math.min(velocity.getY(), 0.1), away.getZ()));
        } else {
            player.setVelocity(new Vector(0, velocity.getY(), 0));
        }
        warn(player);
    }

    // ---- teleports: ender pearls, chorus fruit, portals, commands, plugins ---------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (!active()) return;

        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || !zone.contains(to) || zone.contains(from)) return;

        Player player = event.getPlayer();
        if (!blocked(player)) return;

        event.setCancelled(true);
        warn(player);
    }

    // ---- boats, minecarts, horses and every other mount ----------------------------------------------------------------

    /**
     * Riders get no move event, so every tick the mounts of players in combat are checked: a mount that has crossed
     * into the zone is put back where it last was outside (with its riders).
     */
    private void checkMounts() {
        boolean active = active();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            Entity mount = player.getVehicle();
            if (mount == null) {
                lastOutside.remove(id);
                continue;
            }
            // The mount at the bottom of the stack is the one that moves.
            while (mount.getVehicle() != null) mount = mount.getVehicle();

            Location here = mount.getLocation();
            if (!active || !zone.contains(here)) {
                lastOutside.put(id, here);
                continue;
            }

            Location safe = lastOutside.get(id);
            if (safe == null || zone.contains(safe) || !blocked(player)) continue;

            mount.setVelocity(new Vector(0, 0, 0));
            mount.teleport(safe, PlayerTeleportEvent.TeleportCause.PLUGIN, TeleportFlag.EntityState.RETAIN_PASSENGERS);
            warn(player);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        lastOutside.remove(id);
        lastMessage.remove(id);
    }
}
