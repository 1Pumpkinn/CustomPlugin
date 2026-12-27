package net.rose.customplugin.feature.events;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Owns the server events and starts them on a timer. For each event, {@code events.<key>.auto} turns the timer on,
 * {@code interval-minutes} is the time between two runs (plus or minus {@code jitter-minutes}), and an event only
 * starts when at least {@code events.min-players} are online. The first automatic run comes one interval after the
 * server starts. /event starts and stops them by hand (see {@link EventCommand}).
 */
public final class EventManager {

    private static final long CHECK_TICKS = 20L * 30;

    private final JavaPlugin plugin;
    private final List<ServerEvent> events = new ArrayList<>();
    private final Map<ServerEvent, Long> nextRun = new HashMap<>();
    private BukkitTask task;

    public EventManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void register(ServerEvent event) {
        events.add(event);
        nextRun.put(event, System.currentTimeMillis() + delayMillis(event));
    }

    public List<ServerEvent> events() {
        return List.copyOf(events);
    }

    public ServerEvent byId(String id) {
        for (ServerEvent event : events) {
            if (event.id().equalsIgnoreCase(id)) return event;
        }
        return null;
    }

    public void start() {
        this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::check, CHECK_TICKS, CHECK_TICKS);
    }

    /** Ends every running event and stops the timer. */
    public void shutdown() {
        if (task != null) task.cancel();
        for (ServerEvent event : events) event.stop();
    }

    private void check() {
        FileConfiguration config = plugin.getConfig();
        long now = System.currentTimeMillis();
        int minimum = config.getInt("events.min-players", 2);

        for (ServerEvent event : events) {
            if (!config.getBoolean("events." + event.configKey() + ".auto", false)) continue;
            if (event.isActive() || now < nextRun.getOrDefault(event, 0L)) continue;
            if (Bukkit.getOnlinePlayers().size() < minimum) continue; // try again at the next check

            nextRun.put(event, now + delayMillis(event));
            event.start(null, message -> plugin.getLogger().info("[" + event.displayName() + "] " + message));
        }
    }

    private long delayMillis(ServerEvent event) {
        FileConfiguration config = plugin.getConfig();
        double interval = Math.max(1, config.getDouble("events." + event.configKey() + ".interval-minutes", 60));
        double jitter = Math.max(0, config.getDouble("events." + event.configKey() + ".jitter-minutes", 0));
        double minutes = interval + (jitter > 0 ? ThreadLocalRandom.current().nextDouble(-jitter, jitter) : 0);
        return (long) (Math.max(1, minutes) * 60_000);
    }

    /** A line per event for /event list. */
    public List<Component> describe() {
        List<Component> lines = new ArrayList<>();
        for (ServerEvent event : events) {
            lines.add(Component.text(event.id() + " (" + event.displayName() + "): " + event.status(), NamedTextColor.GRAY));
        }
        return lines;
    }
}
