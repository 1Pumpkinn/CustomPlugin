package net.rose.customplugin.feature.rules;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Shows the rules to players who haven't agreed yet. Until they do they can't walk, hurt or be hurt. Once they agree
 * it never opens on join again.
 */
public final class RulesListener implements Listener {

    private static final long JOIN_DELAY_TICKS = 20L;
    private static final long RESHOW_MILLIS = 2000L;

    private final JavaPlugin plugin;
    private final RulesStore store;
    private final RulesDialogs dialogs;
    /** Players who still have to agree -> when the dialog was last sent to them. */
    private final Map<UUID, Long> pending = new HashMap<>();

    public RulesListener(JavaPlugin plugin, RulesStore store, RulesDialogs dialogs) {
        this.plugin = plugin;
        this.store = store;
        this.dialogs = dialogs;
    }

    /** Holds the player until they press Agree. */
    public void require(Player player) {
        pending.put(player.getUniqueId(), 0L);
        show(player);
    }

    /** Opens the agree dialog for a player who hasn't agreed. */
    private void show(Player player) {
        UUID id = player.getUniqueId();
        if (!player.isOnline() || !pending.containsKey(id)) return;
        pending.put(id, System.currentTimeMillis());
        dialogs.showAgreement(player, () -> {
            pending.remove(id);
            store.accept(id);
        });
    }

    private boolean isPending(Player player) {
        return pending.containsKey(player.getUniqueId());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (store.hasAccepted(player.getUniqueId())) return;
        pending.put(player.getUniqueId(), System.currentTimeMillis());
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> show(player), JOIN_DELAY_TICKS);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pending.remove(event.getPlayer().getUniqueId());
    }

    /** The resource pack prompt and loading screen can cover the dialog, so it is sent again once they are done. */
    @EventHandler
    public void onPackStatus(PlayerResourcePackStatusEvent event) {
        switch (event.getStatus()) {
            case SUCCESSFULLY_LOADED, DECLINED, FAILED_DOWNLOAD, FAILED_RELOAD, INVALID_URL, DISCARDED ->
                    show(event.getPlayer());
            default -> { }
        }
    }

    /** Movement keys only reach the server with no screen open, so the dialog has gone: send it again. */
    @EventHandler
    public void onInput(PlayerInputEvent event) {
        Long shown = pending.get(event.getPlayer().getUniqueId());
        if (shown == null || System.currentTimeMillis() - shown < RESHOW_MILLIS) return;
        var input = event.getInput();
        if (input.isForward() || input.isBackward() || input.isLeft() || input.isRight() || input.isJump()) {
            show(event.getPlayer());
        }
    }

    /** No walking before agreeing. Height can still change, so nobody hangs in the air and gets kicked for flying. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!isPending(event.getPlayer())) return;
        Location from = event.getFrom();
        Location to = event.getTo();
        if (from.getX() == to.getX() && from.getZ() == to.getZ()) return;
        Location held = to.clone();
        held.setX(from.getX());
        held.setZ(from.getZ());
        event.setTo(held);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getCause() == EntityDamageEvent.DamageCause.VOID
                || event.getCause() == EntityDamageEvent.DamageCause.KILL) return;
        boolean victim = event.getEntity() instanceof Player player && isPending(player);
        boolean attacker = event instanceof EntityDamageByEntityEvent hit
                && hit.getDamager() instanceof Player damager && isPending(damager);
        if (victim || attacker) event.setCancelled(true);
    }
}
