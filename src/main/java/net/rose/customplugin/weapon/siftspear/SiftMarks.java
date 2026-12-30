package net.rose.customplugin.weapon.siftspear;

import net.rose.customplugin.api.glow.GlowSource;
import net.rose.customplugin.api.glow.GlowTeams;
import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.feature.spawn.AbilityZone;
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

/** Tracks marks and their aqua glow. Lasts {@link #MARK_TICKS} or until recall, death, quit or spawn. */
final class SiftMarks {

    private static final int MARK_TICKS = 100; // 5s
    private static final int EXPIRE_CHECK_TICKS = 5;

    private final GlowTeams glowTeams;
    private final BukkitTask expireTask;
    /** Marked entity -> owner -> expiry. */
    private final Map<UUID, Map<UUID, Integer>> marked = new HashMap<>();

    SiftMarks(JavaPlugin plugin, GlowTeams glowTeams) {
        this.glowTeams = glowTeams;
        this.expireTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::expireMarks, EXPIRE_CHECK_TICKS, EXPIRE_CHECK_TICKS);
    }

    void mark(Player owner, LivingEntity target) {
        marked.computeIfAbsent(target.getUniqueId(), id -> new HashMap<>())
                .put(owner.getUniqueId(), Bukkit.getCurrentTick() + MARK_TICKS);
        glowTeams.showGlow(target, GlowSource.SIFT_SPEAR, MARK_TICKS);
    }

    /** Targets this owner has marked. */
    List<LivingEntity> targetsMarkedBy(UUID owner) {
        List<LivingEntity> targets = new ArrayList<>();
        int now = Bukkit.getCurrentTick();
        marked.forEach((id, owners) -> {
            if (owners.getOrDefault(owner, 0) > now && Bukkit.getEntity(id) instanceof LivingEntity target
                    && !Targets.isGone(target)) {
                targets.add(target);
            }
        });
        return targets;
    }

    /** Clears all marks on an entity. */
    void clearMarksOn(UUID target) {
        if (marked.remove(target) != null) removeMarkGlow(target);
    }

    /** Removes the spear's glow. */
    private void removeMarkGlow(UUID id) {
        glowTeams.stopGlow(id, GlowSource.SIFT_SPEAR);
        if (Bukkit.getEntity(id) instanceof LivingEntity entity) {
            PotionEffect effect = entity.getPotionEffect(PotionEffectType.GLOWING);
            // longer glows belong to something else
            if (effect != null && !effect.isInfinite() && effect.getDuration() <= MARK_TICKS) {
                entity.removePotionEffect(PotionEffectType.GLOWING);
            }
        }
    }

    /** Clears all of an owner's marks. */
    void clearMarksBy(UUID owner) {
        marked.values().forEach(owners -> owners.remove(owner));
        expireMarks();
    }

    void shutdown() {
        expireTask.cancel();
        for (UUID id : new ArrayList<>(marked.keySet())) glowTeams.stopGlow(id, GlowSource.SIFT_SPEAR);
        marked.clear();
    }

    /** Removes expired or invalid marks. */
    private void expireMarks() {
        int now = Bukkit.getCurrentTick();
        marked.entrySet().removeIf(entry -> {
            UUID id = entry.getKey();
            entry.getValue().values().removeIf(expiry -> expiry <= now);
            boolean empty = entry.getValue().isEmpty();
            if (!empty && Bukkit.getEntity(id) instanceof LivingEntity target
                    && (Targets.isGone(target) || AbilityZone.contains(target))) {
                empty = true;
            }
            if (!empty) return false; // unloaded mobs keep marks until expiry
            removeMarkGlow(id);
            return true;
        });
    }
}
