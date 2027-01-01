package net.rose.customplugin.feature.nocollision;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import net.rose.customplugin.util.AsyncFiles;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Turns player collision off inside the chosen WorldGuard regions (nocollision.yml).
 *
 * <p>The client decides collision from its scoreboard team. TAB sends its own teams, so with TAB the rule has to be
 * forced through TAB's API. Without TAB, players who have no team are put in one that doesn't collide.
 */
public final class NoCollision implements Listener {

    private static final String TEAM = "cp_nocollide";
    private static final long CHECK_TICKS = 5;

    private final JavaPlugin plugin;
    private final File file;
    private final Set<String> regions = new TreeSet<>();
    /** Players whose collision we have turned off. */
    private final Set<UUID> inside = new HashSet<>();
    private boolean tabFailed;

    public NoCollision(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "nocollision.yml");
        for (String region : YamlConfiguration.loadConfiguration(file).getStringList("regions")) {
            regions.add(region.toLowerCase(Locale.ROOT));
        }
    }

    public void start() {
        Team stale = Bukkit.getScoreboardManager().getMainScoreboard().getTeam(TEAM);
        if (stale != null) stale.unregister();
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::update, CHECK_TICKS, CHECK_TICKS);
    }

    public List<String> regions() {
        return List.copyOf(regions);
    }

    public boolean add(String region) {
        boolean added = regions.add(region.toLowerCase(Locale.ROOT));
        if (added) save();
        return added;
    }

    public boolean remove(String region) {
        boolean removed = regions.remove(region.toLowerCase(Locale.ROOT));
        if (removed) save();
        return removed;
    }

    public boolean worldGuardMissing() {
        return !Bukkit.getPluginManager().isPluginEnabled("WorldGuard");
    }

    /** True if any world has a WorldGuard region of this name. */
    public boolean regionExists(String name) {
        return !worldGuardMissing() && Regions.exists(name);
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("regions", new ArrayList<>(regions));
        AsyncFiles.write(plugin, file, yaml.saveToString());
    }

    private void update() {
        boolean active = !regions.isEmpty() && !worldGuardMissing();
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            if (active && Regions.contains(regions, player.getLocation())) {
                inside.add(id);
                apply(player, true); // every time, so /tab reload and team changes are picked up
            } else if (inside.remove(id)) {
                apply(player, false);
            }
        }
    }

    private void apply(Player player, boolean noCollision) {
        player.setCollidable(!noCollision);
        if (applyThroughTab(player, noCollision)) return;

        Scoreboard board = Bukkit.getScoreboardManager().getMainScoreboard();
        Team current = board.getEntryTeam(player.getName());
        if (noCollision) {
            if (current != null) return; // never pull a player out of another plugin's team
            Team team = board.getTeam(TEAM);
            if (team == null) {
                team = board.registerNewTeam(TEAM);
                team.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER);
            }
            team.addEntry(player.getName());
        } else if (current != null && current.getName().equals(TEAM)) {
            current.removeEntry(player.getName());
        }
    }

    /** Returns false if TAB isn't handling this player's team. */
    private boolean applyThroughTab(Player player, boolean noCollision) {
        Plugin tab = Bukkit.getPluginManager().getPlugin("TAB");
        if (tabFailed || tab == null || !tab.isEnabled()) return false;
        try {
            // Looked up every time: /tab reload replaces these objects.
            ClassLoader loader = tab.getClass().getClassLoader();
            Class<?> apiClass = loader.loadClass("me.neznamy.tab.api.TabAPI");
            Class<?> playerClass = loader.loadClass("me.neznamy.tab.api.TabPlayer");
            Object api = apiClass.getMethod("getInstance").invoke(null);
            Method managerGetter = apiClass.getMethod("getNameTagManager");
            Object manager = managerGetter.invoke(api);
            if (manager == null) return false; // nametags are off in TAB
            Object tabPlayer = apiClass.getMethod("getPlayer", UUID.class).invoke(api, player.getUniqueId());
            if (tabPlayer == null) return false;

            Class<?> managerClass = managerGetter.getReturnType();
            Object current = managerClass.getMethod("getCollisionRule", playerClass).invoke(manager, tabPlayer);
            Boolean wanted = noCollision ? Boolean.FALSE : null;
            if (current != wanted) {
                managerClass.getMethod("setCollisionRule", playerClass, Boolean.class).invoke(manager, tabPlayer, wanted);
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            tabFailed = true;
            plugin.getLogger().log(Level.WARNING, "Could not set collision through TAB.", e);
            return false;
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (inside.remove(player.getUniqueId())) apply(player, false);
    }

    public void shutdown() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (inside.contains(player.getUniqueId())) apply(player, false);
        }
        inside.clear();
    }

    /** The only code touching WorldGuard, so the rest still loads without it. */
    private static final class Regions {

        static boolean contains(Set<String> names, Location location) {
            RegionManager manager = WorldGuard.getInstance().getPlatform().getRegionContainer()
                    .get(BukkitAdapter.adapt(location.getWorld()));
            if (manager == null) return false;
            for (String name : names) {
                ProtectedRegion region = manager.getRegion(name);
                if (region != null && region.contains(location.getBlockX(), location.getBlockY(), location.getBlockZ())) {
                    return true;
                }
            }
            return false;
        }

        static boolean exists(String name) {
            return Bukkit.getWorlds().stream().anyMatch(world -> {
                RegionManager manager = WorldGuard.getInstance().getPlatform().getRegionContainer()
                        .get(BukkitAdapter.adapt(world));
                return manager != null && manager.getRegion(name) != null;
            });
        }
    }
}
