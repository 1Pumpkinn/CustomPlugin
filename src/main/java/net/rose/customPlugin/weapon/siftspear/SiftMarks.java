package net.rose.customPlugin.weapon.siftspear;

import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.api.glow.GlowTeams;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Who is marked by whom, and the light blue (aqua) glow that shows it. The color is handled by {@link GlowTeams}. */
final class SiftMarks {

    private static final int MARK_TICKS = 200; // 10s
    private static final int SCAN_TICKS = 5;

    private final GlowTeams glow;
    private final BukkitTask scan;
    /** For every marked entity, when each owner's mark runs out. */
    private final Map<UUID, Map<UUID, Integer>> marked = new HashMap<>();

    SiftMarks(JavaPlugin plugin) {
        this.glow = GlowTeams.get(plugin);
        this.scan = plugin.getServer().getScheduler().runTaskTimer(plugin, this::scan, SCAN_TICKS, SCAN_TICKS);
    }

    void mark(Player owner, LivingEntity target) {
        marked.computeIfAbsent(target.getUniqueId(), id -> new HashMap<>())
                .put(owner.getUniqueId(), Bukkit.getCurrentTick() + MARK_TICKS);
        glow.glow(target, NamedTextColor.AQUA, GlowTeams.PRIORITY_SIFT, MARK_TICKS);
    }

    /** The players, mobs and mannequins this owner currently has marked. */
    List<LivingEntity> markedTargets(UUID owner) {
        List<LivingEntity> players = new ArrayList<>();
        int now = Bukkit.getCurrentTick();
        marked.forEach((id, owners) -> {
            if (Bukkit.getEntity(id) instanceof LivingEntity target && owners.getOrDefault(owner, 0) > now) players.add(target);
        });
        return players;
    }

    void forgetTarget(UUID target) {
        if (marked.remove(target) != null) glow.clear(target, GlowTeams.PRIORITY_SIFT);
    }

    void forgetOwner(UUID owner) {
        marked.values().forEach(owners -> owners.remove(owner));
        scan();
    }

    void shutdown() {
        scan.cancel();
        for (UUID id : new ArrayList<>(marked.keySet())) glow.clear(id, GlowTeams.PRIORITY_SIFT);
        marked.clear();
    }

    private void scan() {
        int now = Bukkit.getCurrentTick();
        marked.entrySet().removeIf(entry -> {
            entry.getValue().values().removeIf(expiry -> expiry <= now);
            if (!entry.getValue().isEmpty()) return false;
            glow.clear(entry.getKey(), GlowTeams.PRIORITY_SIFT);
            return true;
        });
    }
}
