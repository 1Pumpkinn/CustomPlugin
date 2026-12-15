package net.rose.customPlugin.trust;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Who trusts whom (trust.yml). Two players who trust each other can't hurt each other with weapon abilities or
 * passives: every ability asks {@link net.rose.customPlugin.api.target.Targets} whether a player is a valid target,
 * and true damage asks again, and both refuse a mutually trusted player. It has to be mutual (both players run
 * /trust on the other), so nobody can be stopped from defending themselves by a trust they never agreed to.
 * Normal melee and arrow hits are not abilities and are not affected.
 *
 * <p>Static, like {@code AbilityZone}, because the target checks are static.
 */
public final class TrustManager {

    private static TrustManager instance;

    private final JavaPlugin plugin;
    private final File file;
    /** Player -> the players they trust. */
    private final Map<UUID, Set<UUID>> trusted = new HashMap<>();
    /** Pair key (see {@link #pairKey}) -> when the two stopped trusting each other (millis). Used for the bounty wait. */
    private final Map<String, Long> untrustedAt = new HashMap<>();

    public TrustManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "trust.yml");
        load();
    }

    /** Makes this the manager the static checks use. Call once from onEnable. */
    public static void init(TrustManager manager) {
        instance = manager;
    }

    public static void shutdown() {
        instance = null;
    }

    /** Whether the two entities are players who trust each other (so abilities and passives must leave them alone). */
    public static boolean protects(Entity caster, Entity victim) {
        return instance != null
                && caster instanceof Player a
                && victim instanceof Player b
                && instance.mutual(a.getUniqueId(), b.getUniqueId());
    }

    /**
     * Millis until {@code a} and {@code b} may claim each other's bounty after one of them untrusted the other, 0 if
     * there is no wait (they never untrusted, or the wait is over). This stops a trusted friend from untrusting right
     * before the kill to collect the bounty.
     */
    public static long bountyWaitRemaining(Entity a, Entity b) {
        if (instance == null || !(a instanceof Player pa) || !(b instanceof Player pb)) return 0;
        return instance.untrustWaitRemaining(pa.getUniqueId(), pb.getUniqueId());
    }

    // ---- state ------------------------------------------------------------------------------------------------------

    public boolean trusts(UUID player, UUID other) {
        Set<UUID> set = trusted.get(player);
        return set != null && set.contains(other);
    }

    public boolean mutual(UUID a, UUID b) {
        return !a.equals(b) && trusts(a, b) && trusts(b, a);
    }

    public Set<UUID> trustedBy(UUID player) {
        return Set.copyOf(trusted.getOrDefault(player, Set.of()));
    }

    public void add(UUID player, UUID other) {
        trusted.computeIfAbsent(player, id -> new HashSet<>()).add(other);
        untrustedAt.remove(pairKey(player, other));
        save();
    }

    public void remove(UUID player, UUID other) {
        if (removeOne(player, other)) save();
    }

    /**
     * Ends trust in both directions: when either player untrusts the other, neither trusts the other any more, so
     * trusting again needs a new request that the other player accepts or denies.
     *
     * @return whether there was any trust to remove
     */
    public boolean removeBoth(UUID a, UUID b) {
        boolean first = removeOne(a, b);
        boolean second = removeOne(b, a);
        if (first || second) {
            untrustedAt.put(pairKey(a, b), System.currentTimeMillis()); // starts (or restarts) the bounty wait
            save();
        }
        return first || second;
    }

    /** Days two players who stopped trusting each other must wait before they can claim each other's bounty. */
    public int untrustWaitDays() {
        return Math.max(0, plugin.getConfig().getInt("bounty.untrust-wait-days", 3));
    }

    /** Millis left of the post-untrust bounty wait between the two players, 0 if none. */
    public long untrustWaitRemaining(UUID a, UUID b) {
        Long since = untrustedAt.get(pairKey(a, b));
        if (since == null) return 0;
        long left = since + untrustWaitDays() * 86_400_000L - System.currentTimeMillis();
        return Math.max(0, left);
    }

    /** Order-independent key for two players. */
    private static String pairKey(UUID a, UUID b) {
        String x = a.toString();
        String y = b.toString();
        return x.compareTo(y) < 0 ? x + "_" + y : y + "_" + x;
    }

    private boolean removeOne(UUID player, UUID other) {
        Set<UUID> set = trusted.get(player);
        if (set == null || !set.remove(other)) return false;
        if (set.isEmpty()) trusted.remove(player);
        return true;
    }

    // ---- storage ----------------------------------------------------------------------------------------------------

    private void load() {
        trusted.clear();
        untrustedAt.clear();
        if (!file.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        var untrusted = yaml.getConfigurationSection("untrusted");
        if (untrusted != null) {
            for (String key : untrusted.getKeys(false)) {
                long when = untrusted.getLong(key);
                if (when > 0) untrustedAt.put(key, when);
            }
        }
        var section = yaml.getConfigurationSection("trust");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            UUID owner = parse(key);
            if (owner == null) continue;
            Set<UUID> set = new HashSet<>();
            for (String other : section.getStringList(key)) {
                UUID id = parse(other);
                if (id != null) set.add(id);
            }
            if (!set.isEmpty()) trusted.put(owner, set);
        }
        pruneOneWay();
    }

    /** Trust is only ever mutual now; drops one-way entries left over from before (an untrust used to leave one). */
    private void pruneOneWay() {
        boolean changed = false;
        for (var entry : trusted.entrySet()) {
            changed |= entry.getValue().removeIf(other -> !trusts(other, entry.getKey()));
        }
        changed |= trusted.values().removeIf(Set::isEmpty);
        if (changed) save();
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, Set<UUID>> entry : trusted.entrySet()) {
            List<String> ids = entry.getValue().stream().map(UUID::toString).sorted().toList();
            yaml.set("trust." + entry.getKey(), ids);
        }
        // drop waits that are over so the file doesn't grow forever
        long keep = untrustWaitDays() * 86_400_000L;
        untrustedAt.values().removeIf(since -> since + keep <= System.currentTimeMillis());
        untrustedAt.forEach((pair, since) -> yaml.set("untrusted." + pair, since));
        try {
            plugin.getDataFolder().mkdirs();
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save trust.yml: " + e.getMessage());
        }
    }

    private static UUID parse(String text) {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}