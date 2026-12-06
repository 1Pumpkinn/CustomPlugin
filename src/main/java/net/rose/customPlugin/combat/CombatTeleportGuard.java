package net.rose.customPlugin.combat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;

import java.util.Set;

/**
 * A player in combat can't teleport: not with commands (/tpa, /team home, /home...), not with another plugin's
 * teleport, not with ender pearls or chorus fruit. A teleport that was started before combat (a /team home that was
 * counting down) is refused when it finally happens if the player is in combat by then, because the check is made
 * on the teleport itself, not on the command that started it.
 *
 * <p>Teleports that are part of this plugin's own fighting (the Ender Rod swap, the Plague Scythe tether, the spawn
 * zone pushing a player back out) are wrapped in {@link #allow(Runnable)} and let through. Players with
 * {@link CombatListener#BYPASS_PERMISSION} are never stopped.
 */
public final class CombatTeleportGuard implements Listener {

    /** Teleport causes that are a player choosing to teleport (portals, spectating and the like are not). */
    private static final Set<TeleportCause> BLOCKED = Set.of(
            TeleportCause.COMMAND, TeleportCause.PLUGIN, TeleportCause.ENDER_PEARL, TeleportCause.CHORUS_FRUIT);
    /** A "teleport" shorter than this is a plugin nudging the player (a safe-spot fix, say), not an escape. */
    private static final double MIN_DISTANCE_SQUARED = 4.0;

    /** Depth of {@link #allow} calls on the main thread; above 0 the guard lets teleports through. */
    private static int allowing;

    private final CombatListener combat;

    public CombatTeleportGuard(CombatListener combat) {
        this.combat = combat;
    }

    /** Runs a teleport this plugin does on purpose (an ability, not an escape) so the guard lets it through. */
    public static void allow(Runnable teleport) {
        allowing++;
        try {
            teleport.run();
        } finally {
            allowing--;
        }
    }

    private boolean stopped(Player player) {
        return combat.isInCombat(player) && !player.hasPermission(CombatListener.BYPASS_PERMISSION);
    }

    private static void tell(Player player) {
        player.sendMessage(Component.text("You can't teleport while in combat.", NamedTextColor.RED));
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (allowing > 0 || !BLOCKED.contains(event.getCause())) return;
        Player player = event.getPlayer();
        if (!stopped(player)) return;
        if (event.getTo() != null && event.getFrom().getWorld() == event.getTo().getWorld()
                && event.getFrom().distanceSquared(event.getTo()) < MIN_DISTANCE_SQUARED) {
            return;
        }
        event.setCancelled(true);
        tell(player);
    }

    /** Stops the pearl being thrown at all, so it isn't used up for nothing. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPearl(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof EnderPearl pearl) || !(pearl.getShooter() instanceof Player player)) return;
        if (!stopped(player)) return;
        event.setCancelled(true);
        tell(player);
    }

    /** Same for chorus fruit: it isn't eaten if it would only be refused. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChorus(PlayerItemConsumeEvent event) {
        if (event.getItem().getType() != Material.CHORUS_FRUIT) return;
        Player player = event.getPlayer();
        if (!stopped(player)) return;
        event.setCancelled(true);
        tell(player);
    }
}
