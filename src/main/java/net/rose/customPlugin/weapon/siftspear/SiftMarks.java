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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Who is marked by whom, and the light blue (aqua) glow that shows it. The color is handled by {@link GlowTeams}.
 * A mark has no timer: it lasts until its owner uses Sift Recall, or the marked entity dies, leaves or enters the
 * spawn zone.
 */
final class SiftMarks {

    /** The glow is renewed this often with a short claim, so it stays on for as long as the mark does. */
    private static final int GLOW_TICKS = 100;
    private static final int SCAN_TICKS = 5;
    private static final int RENEW_EVERY_SCANS = 4;

    private final GlowTeams glow;
    private final BukkitTask scan;
    /** For every marked entity, the owners who have it marked. */
    private final Map<UUID, Set<UUID>> marked = new HashMap<>();
    private int scans;

    SiftMarks(JavaPlugin plugin) {
        this.glow = GlowTeams.get(plugin);
        this.scan = plugin.getServer().getScheduler().runTaskTimer(plugin, this::scan, SCAN_TICKS, SCAN_TICKS);
    }

    void mark(Player owner, LivingEntity target) {
        marked.computeIfAbsent(target.getUniqueId(), id -> new HashSet<>()).add(owner.getUniqueId());
        glow.glow(target, NamedTextColor.AQUA, GlowTeams.PRIORITY_SIFT, GLOW_TICKS);
    }

    /** The players, mobs and mannequins this owner currently has marked. */
    List<LivingEntity> markedTargets(UUID owner) {
        List<LivingEntity> players = new ArrayList<>();
        marked.forEach((id, owners) -> {
            if (owners.contains(owner) && Bukkit.getEntity(id) instanceof LivingEntity target && !Targets.isGone(target)) {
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
            // The spear never applies more than GLOW_TICKS; a longer Glowing belongs to something else.
            if (effect != null && !effect.isInfinite() && effect.getDuration() <= GLOW_TICKS) {
                entity.removePotionEffect(PotionEffectType.GLOWING);
            }
        }
    }

    /** Ends every mark this owner has (they used the recall, died or left). */
    void forgetOwner(UUID owner) {
        marked.values().forEach(owners -> owners.remove(owner));
        sweep(false);
    }

    void shutdown() {
        scan.cancel();
        for (UUID id : new ArrayList<>(marked.keySet())) glow.clear(id, GlowTeams.PRIORITY_SIFT);
        marked.clear();
    }

    private void scan() {
        sweep(++scans % RENEW_EVERY_SCANS == 0);
    }

    /** Drops marks that ended, and optionally renews the glow of the ones that are still on. */
    private void sweep(boolean renew) {
        marked.entrySet().removeIf(entry -> {
            UUID id = entry.getKey();
            boolean empty = entry.getValue().isEmpty();
            if (!empty && Bukkit.getEntity(id) instanceof LivingEntity target) {
                if (Targets.isGone(target) || AbilityZone.contains(target)) empty = true; // died, left, or went to spawn
                else if (renew) glow.glow(target, NamedTextColor.AQUA, GlowTeams.PRIORITY_SIFT, GLOW_TICKS);
            }
            if (!empty) return false; // (a mob in an unloaded chunk keeps its mark until it is back)
            unglow(id);
            return true;
        });
    }
}
