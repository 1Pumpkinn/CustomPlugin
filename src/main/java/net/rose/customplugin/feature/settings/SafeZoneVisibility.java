package net.rose.customplugin.feature.settings;

import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.rose.customplugin.feature.spawn.SpawnZone;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** For those who turned them off: while in the spawn zone, the other players in it are hidden. They stay in the tab list. */
public final class SafeZoneVisibility implements Listener {

    private static final long UPDATE_TICKS = 10L;

    private final JavaPlugin plugin;
    private final SpawnZone zone;
    private final PlayerSettings settings;
    private final Map<UUID, Set<UUID>> hidden = new HashMap<>();
    private final BukkitTask task;

    public SafeZoneVisibility(JavaPlugin plugin, SpawnZone zone, PlayerSettings settings) {
        this.plugin = plugin;
        this.zone = zone;
        this.settings = settings;
        this.task = Bukkit.getScheduler().runTaskTimer(plugin,
                () -> Bukkit.getOnlinePlayers().forEach(this::update), UPDATE_TICKS, UPDATE_TICKS);
    }

    public void update(Player viewer) {
        boolean showAll = settings.get(viewer.getUniqueId(), Setting.SHOW_SAFE_ZONE_PLAYERS);
        if (showAll && !hidden.containsKey(viewer.getUniqueId())) return;
        Set<UUID> mine = hidden.computeIfAbsent(viewer.getUniqueId(), id -> new HashSet<>());
        boolean viewerInZone = zone.contains(viewer.getLocation());
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other.equals(viewer)) continue;
            boolean hide = !showAll && viewerInZone && zone.contains(other.getLocation());
            if (hide && mine.add(other.getUniqueId())) {
                viewer.hidePlayer(plugin, other);
                ((CraftPlayer) viewer).getHandle().connection.send(ClientboundPlayerInfoUpdatePacket
                        .createPlayerInitializing(List.of(((CraftPlayer) other).getHandle())));
            } else if (!hide && mine.remove(other.getUniqueId())) {
                viewer.showPlayer(plugin, other);
            }
        }
        if (mine.isEmpty()) hidden.remove(viewer.getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player gone = event.getPlayer();
        UUID id = gone.getUniqueId();
        Set<UUID> theirs = hidden.remove(id);
        if (theirs != null) {
            for (UUID otherId : theirs) {
                Player other = Bukkit.getPlayer(otherId);
                if (other != null) gone.showPlayer(plugin, other);
            }
        }
        hidden.forEach((viewerId, set) -> {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (!set.remove(id) || viewer == null) return;
            viewer.showPlayer(plugin, gone);
            ((CraftPlayer) viewer).getHandle().connection.send(new ClientboundPlayerInfoRemovePacket(List.of(id)));
        });
    }

    public void shutdown() {
        task.cancel();
        hidden.forEach((viewerId, set) -> {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer == null) return;
            for (UUID otherId : set) {
                Player other = Bukkit.getPlayer(otherId);
                if (other != null) viewer.showPlayer(plugin, other);
            }
        });
        hidden.clear();
    }
}
