package net.rose.customplugin.feature.leaderboard;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the leaderboard numbers come from: the server's own statistics (player kills, deaths, time played), so they
 * include everything from before the leaderboard existed and need no storage of their own. Offline players are read
 * from the world's stats folder (parsed off the main thread, and only re-read when a file changed); online players use
 * their live values, because their file is only written now and then.
 */
public final class LeaderboardStats {

    public static final int KILLS = 0;
    public static final int DEATHS = 1;
    public static final int PLAY_TICKS = 2;
    public static final int FISHING = 3; // not a server statistic, see FishingCatches

    public record Entry(UUID id, String name, long value) {
    }

    private record Cached(long modified, long[] values) {
    }

    private final Map<UUID, Cached> cache = new ConcurrentHashMap<>();

    private final Map<UUID, String> names = new HashMap<>(); // offline names, looked up once (main thread only)

    /** Reads every stats file in {@code folder}. Safe to call off the main thread. */
    public Map<UUID, long[]> readFiles(File folder) {
        Map<UUID, long[]> result = new HashMap<>();
        if (folder == null) return result;
        File[] files = folder.listFiles((dir, name) -> name.endsWith(".json"));
        if (files == null) return result;

        for (File file : files) {
            String name = file.getName();
            UUID id;
            try {
                id = UUID.fromString(name.substring(0, name.length() - ".json".length()));
            } catch (IllegalArgumentException e) {
                continue;
            }
            long modified = file.lastModified();
            Cached cached = cache.get(id);
            if (cached == null || cached.modified() != modified) {
                long[] values = parse(file);
                if (values != null) {
                    cached = new Cached(modified, values);
                    cache.put(id, cached);
                } else if (cached == null) {
                    continue;
                }
                // else: caught halfway through a save, so keep the last good numbers and read it again next time
            }
            result.put(id, cached.values().clone());
        }
        return result;
    }

    private static long[] parse(File file) {
        try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            JsonObject stats = root.getAsJsonObject("stats");
            JsonObject custom = stats == null ? null : stats.getAsJsonObject("minecraft:custom");
            if (custom == null) return new long[4];
            long play = number(custom, "minecraft:play_time");
            if (play == 0) play = number(custom, "minecraft:play_one_minute"); // the name before 1.21.2
            return new long[]{number(custom, "minecraft:player_kills"), number(custom, "minecraft:deaths"), play, 0};
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static long number(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsLong() : 0;
    }

    /** An online player's current numbers (kills, deaths, ticks played). */
    public static long[] live(Player player) {
        return new long[]{
                player.getStatistic(Statistic.PLAYER_KILLS),
                player.getStatistic(Statistic.DEATHS),
                player.getStatistic(Statistic.PLAY_ONE_MINUTE),
                0};
    }

    /** The {@code size} highest values of one stat (KILLS, DEATHS, PLAY_TICKS or FISHING); players on 0 are left out. */
    public List<Entry> top(Map<UUID, long[]> all, int stat, int size) {
        List<Map.Entry<UUID, long[]>> list = new ArrayList<>();
        for (Map.Entry<UUID, long[]> entry : all.entrySet()) {
            if (entry.getValue()[stat] > 0) list.add(entry);
        }
        list.sort((a, b) -> {
            int byValue = Long.compare(b.getValue()[stat], a.getValue()[stat]);
            return byValue != 0 ? byValue : a.getKey().compareTo(b.getKey());
        });

        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < Math.min(size, list.size()); i++) {
            Map.Entry<UUID, long[]> entry = list.get(i);
            out.add(new Entry(entry.getKey(), nameOf(entry.getKey()), entry.getValue()[stat]));
        }
        return out;
    }

    private String nameOf(UUID id) {
        Player online = Bukkit.getPlayer(id);
        if (online != null) return online.getName();
        String name = names.computeIfAbsent(id, key -> Bukkit.getOfflinePlayer(key).getName());
        return name == null ? "Unknown" : name; // a missing name isn't remembered, so it is looked up again
    }

    /** Ticks as "3d 4h", "12h 30m" or "45m". */
    public static String duration(long ticks) {
        long minutes = ticks / 20 / 60;
        long hours = minutes / 60;
        long days = hours / 24;
        if (days > 0) return days + "d " + (hours % 24) + "h";
        if (hours > 0) return hours + "h " + (minutes % 60) + "m";
        return minutes + "m";
    }
}
