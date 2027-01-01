package net.rose.customplugin.feature.warp;

import net.rose.customplugin.util.AsyncFiles;
import net.kyori.adventure.text.Component;
import net.rose.customplugin.feature.combat.CombatListener;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * The saved warps (warps.yml) and the countdowns of players who are warping. A warp is a named location; /warp
 * &lt;name&gt; starts a countdown (warp.delay-seconds in teams.yml, 10 by default) during which the player can't move,
 * then teleports them. See {@link WarpListener} for what freezes or cancels a warp in progress.
 */
public final class WarpManager {

    public static final int DEFAULT_DELAY_SECONDS = 10;
    private static final Pattern VALID_NAME = Pattern.compile("[A-Za-z0-9_-]{1,32}");

    private record SavedWarp(String name, String world, double x, double y, double z, float yaw, float pitch) {
    }

    private record Countdown(BukkitTask task, String warpName) {
    }

    private final JavaPlugin plugin;
    private final CombatListener combat;
    private final File file;
    /** Lower-case name -> warp, sorted so /warp list is alphabetical. */
    private final Map<String, SavedWarp> warps = new TreeMap<>();
    private final Map<UUID, Countdown> warping = new HashMap<>();
    /** Players our own teleport is moving right now, so the listener doesn't cancel it. */
    private final Set<UUID> arriving = new HashSet<>();

    public WarpManager(JavaPlugin plugin, CombatListener combat) {
        this.plugin = plugin;
        this.combat = combat;
        this.file = new File(plugin.getDataFolder(), "warps.yml");
        load();
    }

    public void load() {
        warps.clear();
        if (!file.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = yaml.getConfigurationSection("warps");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            ConfigurationSection w = section.getConfigurationSection(key);
            if (w == null || w.getString("world") == null) continue;
            warps.put(key.toLowerCase(Locale.ROOT), new SavedWarp(
                    w.getString("name", key), w.getString("world"),
                    w.getDouble("x"), w.getDouble("y"), w.getDouble("z"),
                    (float) w.getDouble("yaw"), (float) w.getDouble("pitch")));
        }
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<String, SavedWarp> entry : warps.entrySet()) {
            SavedWarp w = entry.getValue();
            String path = "warps." + entry.getKey();
            yaml.set(path + ".name", w.name());
            yaml.set(path + ".world", w.world());
            yaml.set(path + ".x", w.x());
            yaml.set(path + ".y", w.y());
            yaml.set(path + ".z", w.z());
            yaml.set(path + ".yaw", (double) w.yaw());
            yaml.set(path + ".pitch", (double) w.pitch());
        }
        AsyncFiles.write(plugin, file, yaml.saveToString());
    }

    public static boolean validName(String name) {
        return VALID_NAME.matcher(name).matches();
    }

    /** Creates the warp, or moves it if the name is taken. Returns true if it already existed. */
    public boolean set(String name, Location location) {
        String key = name.toLowerCase(Locale.ROOT);
        boolean existed = warps.containsKey(key);
        warps.put(key, new SavedWarp(name, location.getWorld().getName(), location.getX(), location.getY(),
                location.getZ(), location.getYaw(), location.getPitch()));
        save();
        return existed;
    }

    public boolean delete(String name) {
        boolean removed = warps.remove(name.toLowerCase(Locale.ROOT)) != null;
        if (removed) save();
        return removed;
    }

    public boolean exists(String name) {
        return warps.containsKey(name.toLowerCase(Locale.ROOT));
    }

    /** The warps' names as they were typed when they were set. */
    public List<String> names() {
        List<String> names = new ArrayList<>();
        for (SavedWarp w : warps.values()) names.add(w.name());
        return names;
    }

    /** Where the warp is, or null if it doesn't exist or its world isn't loaded. */
    private Location locationOf(SavedWarp warp) {
        World world = Bukkit.getWorld(warp.world());
        if (world == null) return null;
        return new Location(world, warp.x(), warp.y(), warp.z(), warp.yaw(), warp.pitch());
    }

    public int delaySeconds() {
        return Math.max(0, plugin.getConfig().getInt("warp.delay-seconds", DEFAULT_DELAY_SECONDS));
    }

    public boolean isWarping(Player player) {
        return warping.containsKey(player.getUniqueId());
    }

    public boolean isArriving(Player player) {
        return arriving.contains(player.getUniqueId());
    }

    /** Starts the countdown to the warp. Tells the player why if it can't start. */
    public void start(Player player, String name) {
        SavedWarp warp = warps.get(name.toLowerCase(Locale.ROOT));
        if (warp == null) {
            player.sendMessage(Component.text("There is no warp called '" + name + "'.", NamedTextColor.RED));
            return;
        }
        start(player, warp.name(), () -> locationOf(warp));
    }

    /**
     * The same countdown to any destination (team home and warp). The destination is asked for again when the
     * countdown ends; null means it isn't available.
     */
    public void start(Player player, String label, Supplier<Location> destination) {
        if (destination.get() == null) {
            player.sendMessage(Component.text("The world of " + label + " isn't loaded.", NamedTextColor.RED));
            return;
        }
        if (isWarping(player)) {
            player.sendMessage(Component.text("You are already warping.", NamedTextColor.RED));
            return;
        }
        if (inCombat(player)) {
            player.sendMessage(Component.text("You can't warp while in combat.", NamedTextColor.RED));
            return;
        }

        UUID id = player.getUniqueId();
        int delay = delaySeconds();
        if (delay == 0) {
            teleport(player, label, destination);
            return;
        }

        player.sendMessage(Component.text("Warping to " + label + " in " + delay + " seconds. Don't move!",
                NamedTextColor.YELLOW));
        int[] left = {delay};
        // The task ends itself. If it only stopped through the map and never got in there (the line after it failing,
        // as when the jar is swapped under a running server), it would teleport the player every second forever.
        BukkitTask[] self = new BukkitTask[1];
        self[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            Player online = Bukkit.getPlayer(id);
            if (online == null || !online.isOnline() || online.isDead()) {
                self[0].cancel();
                stop(id);
                return;
            }
            // Getting into combat during the countdown cancels it: nobody warps out of a fight.
            if (inCombat(online)) {
                self[0].cancel();
                cancel(online, "you are in combat");
                return;
            }
            if (left[0] <= 0) {
                self[0].cancel();
                stop(id);
                teleport(online, label, destination);
                return;
            }
            online.sendActionBar(Component.text("Warping to " + label + " in " + left[0] + "s", NamedTextColor.AQUA));
            online.playSound(online.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.6f, 1.2f);
            online.getWorld().spawnParticle(Particle.PORTAL, online.getLocation().add(0, 1, 0), 12, 0.3, 0.6, 0.3, 0.4);
            left[0]--;
        }, 0L, 20L);
        warping.put(id, new Countdown(self[0], label));
    }

    private boolean inCombat(Player player) {
        return combat != null && combat.isInCombat(player) && !player.hasPermission(CombatListener.BYPASS_PERMISSION);
    }

    /** Ends a countdown without teleporting. */
    private void stop(UUID id) {
        Countdown countdown = warping.remove(id);
        if (countdown != null) countdown.task().cancel();
    }

    /** Cancels the player's warp (if any) and tells them why. */
    public void cancel(Player player, String reason) {
        Countdown countdown = warping.remove(player.getUniqueId());
        if (countdown == null) return;
        countdown.task().cancel();
        player.sendMessage(Component.text("Warp cancelled: " + reason + ".", NamedTextColor.RED));
        player.sendActionBar(Component.text("Warp cancelled", NamedTextColor.RED));
    }

    /** Drops a countdown silently (the player left). */
    public void forget(Player player) {
        stop(player.getUniqueId());
    }

    private void teleport(Player player, String label, Supplier<Location> destination) {
        Location target = destination.get();
        if (target == null) {
            player.sendMessage(Component.text(label + " is no longer available.", NamedTextColor.RED));
            return;
        }
        if (inCombat(player)) {
            player.sendMessage(Component.text("You can't warp while in combat.", NamedTextColor.RED));
            return;
        }
        UUID id = player.getUniqueId();
        arriving.add(id);
        player.teleportAsync(target).whenComplete((ok, error) -> Bukkit.getScheduler().runTask(plugin, () -> {
            arriving.remove(id);
            if (error != null || !Boolean.TRUE.equals(ok)) {
                player.sendMessage(Component.text("The warp failed.", NamedTextColor.RED));
                return;
            }
            player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1f);
            player.getWorld().spawnParticle(Particle.REVERSE_PORTAL, player.getLocation().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.2);
        }));
    }

    public void shutdown() {
        for (Countdown countdown : warping.values()) countdown.task().cancel();
        warping.clear();
        arriving.clear();
    }
}
