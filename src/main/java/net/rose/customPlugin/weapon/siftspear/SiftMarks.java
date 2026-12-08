package net.rose.customPlugin.weapon.siftspear;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Who is marked by whom, and the light blue glow that shows it (a glow takes its color from a scoreboard team). */
final class SiftMarks {

    private static final String TEAM_NAME = "cp_sift_aqua";
    private static final int MARK_TICKS = 200; // 10s
    private static final int SCAN_TICKS = 5;

    private final Scoreboard scoreboard;
    private final Team team;
    private final BukkitTask scan;
    private final Map<UUID, Mark> marked = new HashMap<>();

    /** One marked entity: its team entry, the team it came from and when each owner's mark runs out. */
    private static final class Mark {
        private final String entry;
        private final String previousTeam;
        private final Map<UUID, Integer> expiryByOwner = new HashMap<>();

        private Mark(String entry, String previousTeam) {
            this.entry = entry;
            this.previousTeam = previousTeam;
        }
    }

    SiftMarks(JavaPlugin plugin) {
        this.scoreboard = plugin.getServer().getScoreboardManager().getMainScoreboard();
        Team old = scoreboard.getTeam(TEAM_NAME); // left over from a crash
        if (old != null) old.unregister();
        this.team = scoreboard.registerNewTeam(TEAM_NAME);
        this.team.color(NamedTextColor.AQUA);
        this.scan = plugin.getServer().getScheduler().runTaskTimer(plugin, this::scan, SCAN_TICKS, SCAN_TICKS);
    }

    void mark(Player owner, LivingEntity target) {
        Mark mark = marked.computeIfAbsent(target.getUniqueId(), id -> {
            String entry = target instanceof Player player ? player.getName() : id.toString();
            Team previous = scoreboard.getEntryTeam(entry);
            return new Mark(entry, previous == null || previous.equals(team) ? null : previous.getName());
        });
        mark.expiryByOwner.put(owner.getUniqueId(), Bukkit.getCurrentTick() + MARK_TICKS);
        team.addEntry(mark.entry);
        target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, MARK_TICKS, 0, false, false, true));
    }

    /** The online players this owner currently has marked. */
    List<Player> markedPlayers(UUID owner) {
        List<Player> players = new ArrayList<>();
        int now = Bukkit.getCurrentTick();
        marked.forEach((id, mark) -> {
            Player player = Bukkit.getPlayer(id);
            if (player != null && mark.expiryByOwner.getOrDefault(owner, 0) > now) players.add(player);
        });
        return players;
    }

    void forgetTarget(UUID target) {
        Mark mark = marked.remove(target);
        if (mark != null) restore(mark);
    }

    void forgetOwner(UUID owner) {
        marked.values().forEach(mark -> mark.expiryByOwner.remove(owner));
        scan();
    }

    void shutdown() {
        scan.cancel();
        marked.values().forEach(this::restore);
        marked.clear();
        team.unregister();
    }

    private void scan() {
        int now = Bukkit.getCurrentTick();
        marked.entrySet().removeIf(entry -> {
            Mark mark = entry.getValue();
            mark.expiryByOwner.values().removeIf(expiry -> expiry <= now);
            if (!mark.expiryByOwner.isEmpty()) return false;
            restore(mark);
            return true;
        });
        // Another glow (the Santa Hat's) may have put an expired target back in our team afterwards.
        Set<String> live = marked.values().stream().map(mark -> mark.entry).collect(Collectors.toSet());
        for (String entry : List.copyOf(team.getEntries())) {
            if (!live.contains(entry)) team.removeEntry(entry);
        }
    }

    /** Puts the target back in its old team. The glow effect itself runs out on its own. */
    private void restore(Mark mark) {
        if (!team.equals(scoreboard.getEntryTeam(mark.entry))) return; // something else moved them since
        team.removeEntry(mark.entry);
        if (mark.previousTeam == null) return;
        Team previous = scoreboard.getTeam(mark.previousTeam);
        if (previous != null) previous.addEntry(mark.entry);
    }
}
