package net.rose.customPlugin.weapon.gravestonemace;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Roots players in place: the listener cancels every step and jump of a rooted player (looking around and falling are
 * fine). A small task marks the root with rubble at their feet and drops it once it has run out.
 */
public final class RootEffect {

    private static final int PARTICLE_EVERY_TICKS = 4;

    private final Map<UUID, Long> rootedUntil = new HashMap<>();
    private final BukkitTask task;

    public RootEffect(JavaPlugin plugin) {
        this.task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, PARTICLE_EVERY_TICKS,
                PARTICLE_EVERY_TICKS);
    }

    public void root(Player player, int ticks) {
        rootedUntil.put(player.getUniqueId(), System.currentTimeMillis() + ticks * 50L);
    }

    public boolean isRooted(Player player) {
        Long until = rootedUntil.get(player.getUniqueId());
        if (until == null) return false;
        if (until <= System.currentTimeMillis()) {
            rootedUntil.remove(player.getUniqueId());
            return false;
        }
        return true;
    }

    public void clear(Player player) {
        rootedUntil.remove(player.getUniqueId());
    }

    public void shutdown() {
        task.cancel();
        rootedUntil.clear();
    }

    private void tick() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, Long>> it = rootedUntil.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Long> entry = it.next();
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline() || player.isDead() || entry.getValue() <= now) {
                it.remove();
                continue;
            }
            Location feet = player.getLocation().add(0, 0.1, 0);
            player.getWorld().spawnParticle(Particle.BLOCK, feet, 6, 0.4, 0.05, 0.4, 0.0,
                    Material.DEEPSLATE.createBlockData());
        }
    }
}
