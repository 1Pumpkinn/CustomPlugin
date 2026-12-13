package net.rose.customPlugin.weapon.siftspear;

import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.api.glow.GlowTeams;
import net.rose.customPlugin.api.target.Targets;
import net.rose.customPlugin.spawn.AbilityZone;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Who is marked by whom, and the light blue (aqua) glow that shows it. The color is handled by {@link GlowTeams}.
 * A mark lasts {@link #MARK_TICKS} (5s) from the last hit, or until its owner uses Sift Recall, or the marked
 * entity dies, leaves or enters the spawn zone.
 */
final class SiftMarks {

    private static final int MARK_TICKS = 100; // 5s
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
            if (owners.getOrDefault(owner, 0) > now && Bukkit.getEntity(id) instanceof LivingEntity target
                    && !Targets.isGone(target)) {
                players.add(target);
            }
        });
        return players;
    }

    void forgetTarget(UUID target) {
        if (marked.remove(target) != null) unglow(target);
    }

    /** Ends the spear's glow on an entity now, and takes the Glowing effect off too if it is the short one the spear put on. */
    private void unglow(UUID id) {
        glow.clear(id, GlowTeams.PRIORITY_SIFT);
        if (Bukkit.getEntity(id) instanceof LivingEntity entity) {
            PotionEffect effect = entity.getPotionEffect(PotionEffectType.GLOWING);
            // The spear never applies more than MARK_TICKS; a longer Glowing belongs to something else.
            if (effect != null && !effect.isInfinite() && effect.getDuration() <= MARK_TICKS) {
                entity.removePotionEffect(PotionEffectType.GLOWING);
            }
        }
    }

    /** Ends every mark this owner has (they used the recall, died or left). */
    void forgetOwner(UUID owner) {
        marked.values().forEach(owners -> owners.remove(owner));
        scan();
    }

    void shutdown() {
        scan.cancel();
        for (UUID id : new ArrayList<>(marked.keySet())) glow.clear(id, GlowTeams.PRIORITY_SIFT);
        marked.clear();
    }

    /** Drops marks that ran out, or whose entity died, left or went to spawn. */
    private void scan() {
        int now = Bukkit.getCurrentTick();
        marked.entrySet().removeIf(entry -> {
            UUID id = entry.getKey();
            entry.getValue().values().removeIf(expiry -> expiry <= now);
            boolean empty = entry.getValue().isEmpty();
            if (!empty && Bukkit.getEntity(id) instanceof LivingEntity target
                    && (Targets.isGone(target) || AbilityZone.contains(target))) {
                empty = true;
            }
            if (!empty) return false; // (a mob in an unloaded chunk keeps its mark until it runs out)
            unglow(id);
            return true;
        });
    }
}
