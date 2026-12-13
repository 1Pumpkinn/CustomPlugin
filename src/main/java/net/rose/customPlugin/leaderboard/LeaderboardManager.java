package net.rose.customPlugin.leaderboard;

import de.oliver.fancyholograms.api.FancyHologramsPlugin;
import de.oliver.fancyholograms.api.HologramManager;
import de.oliver.fancyholograms.api.data.TextHologramData;
import de.oliver.fancyholograms.api.data.property.Visibility;
import de.oliver.fancyholograms.api.hologram.Hologram;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The top-10 leaderboard holograms. Needs the FancyHolograms plugin: it draws the text, this class decides who sees what.
 *
 * <p>Every board is nine holograms (a list for each tab, and each tab's label in a "selected" and an "unselected"
 * look) that are only shown to players on request ({@link Visibility#MANUAL}). Which of them a player sees depends on
 * the tab that player picked, so one player can read deaths while another reads kills on the same board. The tab
 * labels sit above or below the list; each has a click box (an invisible interaction entity, since FancyHolograms
 * has no clicks of its own) that picks that tab for whoever clicked it, left or right click.
 *
 * <p>The boards are saved in leaderboards.yml, the holograms themselves are not persistent (this class creates them
 * again on every start), and the click boxes are rebuilt whenever their chunk is loaded. The numbers come from
 * {@link LeaderboardStats}.
 */
public final class LeaderboardManager implements Listener {

    private static final int ROWS = 10;
    private static final int LINES = ROWS + 1; // the title and the rows
    private static final double LINE_HEIGHT = 0.23; // blocks per text line at scale 1
    private static final double TAB_GAP = 0.12;
    private static final double TAB_SPACING = 1.5; // between the centres of two tab labels, at scale 1
    private static final int VIEW_DISTANCE = 48;
    private static final double REACH = 12; // how close you stand to a board for /leaderboard remove and turn

    private static final Color BOARD_BACKGROUND = Color.fromARGB(150, 0, 0, 0);
    private static final Color TAB_OFF_BACKGROUND = Color.fromARGB(110, 0, 0, 0);
    private static final Color TAB_ON_BACKGROUND = Color.fromARGB(200, 70, 55, 0);

    private final class Board {
        final int id;
        final Location base; // bottom centre of the list; its yaw is the way the board faces
        final boolean tabsOnTop;
        final Hologram[] lists = new Hologram[3];
        final Hologram[] tabsOn = new Hologram[3];
        final Hologram[] tabsOff = new Hologram[3];
        final Interaction[] boxes = new Interaction[3];

        Board(int id, Location base, boolean tabsOnTop) {
            this.id = id;
            this.base = base;
            this.tabsOnTop = tabsOnTop;
        }

        String name(String part, LeaderboardTab tab) {
            return "cp_lb_" + id + "_" + part + "_" + tab.name().toLowerCase();
        }
    }

    private final JavaPlugin plugin;
    private final LeaderboardStats stats = new LeaderboardStats();
    private final File file;
    private final List<Board> boards = new ArrayList<>();
    private final Map<UUID, LeaderboardTab> selected = new HashMap<>();
    private final Map<UUID, LeaderboardTab> boxTabs = new HashMap<>(); // click box entity -> the tab it picks
    private final Map<LeaderboardTab, List<String>> texts = new EnumMap<>(LeaderboardTab.class);
    private BukkitTask maintainTask;
    private BukkitTask refreshTask;
    private boolean warnedNoStats;

    public LeaderboardManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "leaderboards.yml");
        for (LeaderboardTab tab : LeaderboardTab.values()) texts.put(tab, render(tab, null));
    }

    // ---- settings ---------------------------------------------------------------------------------------------------

    private double scale() {
        return Math.max(0.2, plugin.getConfig().getDouble("leaderboard.scale", 1.0));
    }

    private int refreshSeconds() {
        return Math.max(5, plugin.getConfig().getInt("leaderboard.refresh-seconds", 30));
    }

    /** Whether tabs go above the list (the default) or below it, for boards placed without saying. */
    public boolean defaultTabsOnTop() {
        return !"bottom".equalsIgnoreCase(plugin.getConfig().getString("leaderboard.tabs", "top"));
    }

    // ---- start / stop -----------------------------------------------------------------------------------------------

    public void start() {
        load();
        maintainTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::maintain, 20L, 100L);
        long period = refreshSeconds() * 20L;
        refreshTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::refresh, 40L, period);
    }

    public void shutdown() {
        if (maintainTask != null) maintainTask.cancel();
        if (refreshTask != null) refreshTask.cancel();
        for (Board board : boards) despawn(board);
    }

    // ---- boards -----------------------------------------------------------------------------------------------------

    private void load() {
        boards.clear();
        if (!file.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = yaml.getConfigurationSection("boards");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            ConfigurationSection b = section.getConfigurationSection(key);
            if (b == null) continue;
            World world = Bukkit.getWorld(b.getString("world", ""));
            int id;
            try {
                id = Integer.parseInt(key);
            } catch (NumberFormatException e) {
                continue;
            }
            if (world == null) continue;
            Location base = new Location(world, b.getDouble("x"), b.getDouble("y"), b.getDouble("z"),
                    (float) b.getDouble("yaw"), 0f);
            boards.add(new Board(id, base, !"bottom".equalsIgnoreCase(b.getString("tabs", "top"))));
        }
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Board board : boards) {
            String path = "boards." + board.id + ".";
            yaml.set(path + "world", board.base.getWorld().getName());
            yaml.set(path + "x", board.base.getX());
            yaml.set(path + "y", board.base.getY());
            yaml.set(path + "z", board.base.getZ());
            yaml.set(path + "yaw", (double) board.base.getYaw());
            yaml.set(path + "tabs", board.tabsOnTop ? "top" : "bottom");
        }
        try {
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save leaderboards.yml: " + e.getMessage());
        }
    }

    /**
     * Places a board 3 blocks in front of {@code player}, facing them (snapped to north, east, south or west so
     * the tab click boxes line up with the labels).
     */
    public void place(Player player, boolean tabsOnTop) {
        float facing = Math.round(player.getLocation().getYaw() / 90f) * 90f;
        double radians = Math.toRadians(facing);
        double x = Math.floor(player.getLocation().getX() - Math.sin(radians) * 3) + 0.5;
        double z = Math.floor(player.getLocation().getZ() + Math.cos(radians) * 3) + 0.5;
        double y = player.getLocation().getY() + (tabsOnTop ? 0.6 : 1.1);

        int id = 1;
        for (Board board : boards) id = Math.max(id, board.id + 1);
        Board board = new Board(id, new Location(player.getWorld(), x, y, z, facing + 180f, 0f), tabsOnTop);
        boards.add(board);
        save();
        spawn(board);
    }

    private Board nearest(Location at) {
        Board best = null;
        double bestDistance = REACH * REACH;
        for (Board board : boards) {
            if (!board.base.getWorld().equals(at.getWorld())) continue;
            double distance = board.base.clone().add(0, LINES * LINE_HEIGHT * scale() / 2, 0).distanceSquared(at);
            if (distance <= bestDistance) {
                bestDistance = distance;
                best = board;
            }
        }
        return best;
    }

    /** Removes the board closest to {@code at} (within 12 blocks). */
    public boolean removeNearest(Location at) {
        Board board = nearest(at);
        if (board == null) return false;
        despawn(board);
        boards.remove(board);
        save();
        return true;
    }

    /** Turns the closest board round, in case it faces the wrong way. */
    public boolean turnNearest(Location at) {
        Board board = nearest(at);
        if (board == null) return false;
        board.base.setYaw(board.base.getYaw() + 180f);
        save();
        despawn(board);
        spawn(board);
        return true;
    }

    public int count() {
        return boards.size();
    }

    public List<String> describe() {
        List<String> lines = new ArrayList<>();
        for (Board board : boards) {
            lines.add("#" + board.id + " " + board.base.getWorld().getName() + " "
                    + board.base.getBlockX() + " " + board.base.getBlockY() + " " + board.base.getBlockZ()
                    + " (tabs " + (board.tabsOnTop ? "on top" : "below") + ")");
        }
        return lines;
    }

    // ---- building a board -------------------------------------------------------------------------------------------

    /** The way a person looking at the board has their right hand. */
    private static double[] right(float yaw) {
        double radians = Math.toRadians(yaw);
        return new double[]{Math.cos(radians), Math.sin(radians)};
    }

    private void spawn(Board board) {
        despawn(board);
        double s = scale();
        double[] right = right(board.base.getYaw());
        double listHeight = LINES * LINE_HEIGHT * s;
        double tabY = board.tabsOnTop
                ? board.base.getY() + listHeight + TAB_GAP * s
                : board.base.getY() - TAB_GAP * s - LINE_HEIGHT * s;

        for (LeaderboardTab tab : LeaderboardTab.values()) {
            int i = tab.ordinal();
            board.lists[i] = hologram(board.name("list", tab), board.base, texts.get(tab), BOARD_BACKGROUND, s);

            double offset = (i - 1) * TAB_SPACING * s;
            Location at = new Location(board.base.getWorld(), board.base.getX() + right[0] * offset, tabY,
                    board.base.getZ() + right[1] * offset, board.base.getYaw(), 0f);
            board.tabsOn[i] = hologram(board.name("on", tab), at, List.of(tabLabel(tab, true)), TAB_ON_BACKGROUND, s);
            board.tabsOff[i] = hologram(board.name("off", tab), at, List.of(tabLabel(tab, false)), TAB_OFF_BACKGROUND, s);
        }
        spawnBoxes(board, right, tabY, s);
        for (Player player : Bukkit.getOnlinePlayers()) show(player, board);
    }

    private void spawnBoxes(Board board, double[] right, double tabY, double s) {
        if (!board.base.getWorld().isChunkLoaded(board.base.getBlockX() >> 4, board.base.getBlockZ() >> 4)) return;
        for (LeaderboardTab tab : LeaderboardTab.values()) {
            int i = tab.ordinal();
            double offset = (i - 1) * TAB_SPACING * s;
            Location at = new Location(board.base.getWorld(), board.base.getX() + right[0] * offset,
                    tabY - 0.05 * s, board.base.getZ() + right[1] * offset);
            Interaction box = board.base.getWorld().spawn(at, Interaction.class, made -> {
                made.setInteractionWidth((float) (TAB_SPACING * 0.93 * s));
                made.setInteractionHeight((float) ((LINE_HEIGHT + 0.12) * s));
                made.setResponsive(true);
                made.setInvulnerable(true);
                made.setGravity(false);
                made.setPersistent(false); // rebuilt by maintain(), never saved with the chunk
            });
            board.boxes[i] = box;
            boxTabs.put(box.getUniqueId(), tab);
        }
    }

    private Hologram hologram(String name, Location at, List<String> lines, Color background, double s) {
        HologramManager manager = FancyHologramsPlugin.get().getHologramManager();
        manager.getHologram(name).ifPresent(manager::removeHologram); // a leftover from before a reload

        TextHologramData data = new TextHologramData(name, at.clone());
        data.setText(new ArrayList<>(lines));
        data.setBackground(background);
        data.setBillboard(Display.Billboard.FIXED);
        data.setScale(new Vector3f((float) s, (float) s, (float) s));
        data.setTextAlignment(TextDisplay.TextAlignment.CENTER);
        data.setTextShadow(true);
        data.setBrightness(new Display.Brightness(15, 15));
        data.setVisibility(Visibility.MANUAL);
        data.setVisibilityDistance(VIEW_DISTANCE);
        data.setPersistent(false);

        Hologram hologram = manager.create(data);
        manager.addHologram(hologram);
        return hologram;
    }

    private void despawn(Board board) {
        HologramManager manager = FancyHologramsPlugin.get().getHologramManager();
        for (Hologram[] group : new Hologram[][]{board.lists, board.tabsOn, board.tabsOff}) {
            for (int i = 0; i < group.length; i++) {
                if (group[i] == null) continue;
                for (Player player : Bukkit.getOnlinePlayers()) group[i].forceHideHologram(player);
                manager.removeHologram(group[i]);
                group[i] = null;
            }
        }
        for (int i = 0; i < board.boxes.length; i++) {
            Interaction box = board.boxes[i];
            if (box == null) continue;
            boxTabs.remove(box.getUniqueId());
            box.remove();
            board.boxes[i] = null;
        }
    }

    private static String tabLabel(LeaderboardTab tab, boolean selected) {
        return selected
                ? "<bold><" + tab.color() + ">[ " + tab.label() + " ]"
                : "<gray>" + tab.label();
    }

    // ---- who sees what ----------------------------------------------------------------------------------------------

    private LeaderboardTab selection(Player player) {
        return selected.getOrDefault(player.getUniqueId(), LeaderboardTab.KILLS);
    }

    /** Shows {@code player} the list of their tab, that tab as selected and the other two as plain labels. */
    private void show(Player player, Board board) {
        LeaderboardTab chosen = selection(player);
        for (LeaderboardTab tab : LeaderboardTab.values()) {
            int i = tab.ordinal();
            toggle(player, board.lists[i], tab == chosen);
            toggle(player, board.tabsOn[i], tab == chosen);
            toggle(player, board.tabsOff[i], tab != chosen);
        }
    }

    private static void toggle(Player player, Hologram hologram, boolean visible) {
        if (hologram == null) return;
        if (visible) hologram.forceShowHologram(player);
        else hologram.forceHideHologram(player);
    }

    private void showAll(Player player) {
        for (Board board : boards) show(player, board);
    }

    private void select(Player player, LeaderboardTab tab) {
        if (selection(player) != tab) {
            selected.put(player.getUniqueId(), tab);
            showAll(player);
        }
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.4f);
    }

    // ---- keeping the boards alive -----------------------------------------------------------------------------------

    /** Every few seconds: rebuilds a board whose click boxes were lost (their chunk unloaded and loaded again). */
    private void maintain() {
        for (Board board : boards) {
            World world = board.base.getWorld();
            if (world == null) continue;
            boolean loaded = world.isChunkLoaded(board.base.getBlockX() >> 4, board.base.getBlockZ() >> 4);
            if (!loaded) continue;
            boolean intact = true;
            for (Interaction box : board.boxes) {
                if (box == null || !box.isValid()) {
                    intact = false;
                    break;
                }
            }
            if (!intact) spawn(board);
        }
    }

    // ---- the numbers ------------------------------------------------------------------------------------------------

    private File statsFolder() {
        List<World> worlds = Bukkit.getWorlds();
        if (worlds.isEmpty()) return null;
        File root = worlds.get(0).getWorldFolder();
        for (String relative : new String[]{"stats", "players/stats"}) {
            File folder = new File(root, relative);
            if (folder.isDirectory()) return folder;
        }
        return null;
    }

    /** Re-reads the numbers (off the main thread) and rewrites every board. */
    public void refresh() {
        File folder = statsFolder();
        if (folder == null && !warnedNoStats) {
            warnedNoStats = true;
            plugin.getLogger().warning("Leaderboard: no stats folder found in the main world, so only players who are online are listed.");
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Map<UUID, long[]> fromFiles;
            try {
                fromFiles = stats.readFiles(folder);
            } catch (RuntimeException e) {
                fromFiles = new HashMap<>();
            }
            Map<UUID, long[]> result = fromFiles;
            try {
                Bukkit.getScheduler().runTask(plugin, () -> publish(result));
            } catch (RuntimeException ignored) {
                // the plugin is shutting down
            }
        });
    }

    /** Rebuilds the board holograms too (for /leaderboard refresh). */
    public void respawnAll() {
        for (Board board : boards) spawn(board);
        refresh();
    }

    private void publish(Map<UUID, long[]> fromFiles) {
        Map<UUID, long[]> all = new HashMap<>(fromFiles);
        for (Player player : Bukkit.getOnlinePlayers()) all.put(player.getUniqueId(), LeaderboardStats.live(player));

        texts.put(LeaderboardTab.KILLS, render(LeaderboardTab.KILLS, stats.top(all, LeaderboardStats.KILLS, ROWS)));
        texts.put(LeaderboardTab.PLAYTIME, render(LeaderboardTab.PLAYTIME, stats.top(all, LeaderboardStats.PLAY_TICKS, ROWS)));
        texts.put(LeaderboardTab.DEATHS, render(LeaderboardTab.DEATHS, stats.top(all, LeaderboardStats.DEATHS, ROWS)));

        for (Board board : boards) {
            for (LeaderboardTab tab : LeaderboardTab.values()) {
                Hologram list = board.lists[tab.ordinal()];
                if (list == null || !(list.getData() instanceof TextHologramData data)) continue;
                data.setText(new ArrayList<>(texts.get(tab)));
                list.queueUpdate();
            }
        }
    }

    /** The lines of one tab's list: a title, then exactly {@link #ROWS} rows so every list is the same height. */
    private static List<String> render(LeaderboardTab tab, List<LeaderboardStats.Entry> top) {
        String color = tab.color();
        List<String> lines = new ArrayList<>();
        lines.add("<bold><" + color + ">TOP " + ROWS + " " + tab.label().toUpperCase());

        if (top == null) {
            lines.add("<gray>Loading...");
        } else if (top.isEmpty()) {
            lines.add("<gray>Nobody yet");
        } else {
            for (int i = 0; i < top.size(); i++) {
                LeaderboardStats.Entry entry = top.get(i);
                String rank = switch (i) {
                    case 0 -> "<gold>";
                    case 1 -> "<#c0c0c0>";
                    case 2 -> "<#cd7f32>";
                    default -> "<gray>";
                };
                String value = tab == LeaderboardTab.PLAYTIME
                        ? LeaderboardStats.duration(entry.value())
                        : String.valueOf(entry.value());
                lines.add(rank + "#" + (i + 1) + " <white>" + entry.name() + " <dark_gray>- <" + color + ">" + value);
            }
        }
        while (lines.size() < LINES) lines.add(" ");
        return lines;
    }

    // ---- clicks and joins -------------------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRightClick(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Interaction box)) return;
        LeaderboardTab tab = boxTabs.get(box.getUniqueId());
        if (tab == null) return;
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return; // the event fires once per hand
        select(event.getPlayer(), tab);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLeftClick(PrePlayerAttackEntityEvent event) {
        Entity clicked = event.getAttacked();
        LeaderboardTab tab = boxTabs.get(clicked.getUniqueId());
        if (tab == null) return;
        event.setCancelled(true);
        select(event.getPlayer(), tab);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // After FancyHolograms has handled the join, so what it decided about this player can't undo ours.
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) showAll(player);
        }, 20L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        selected.remove(player.getUniqueId());
        // Forget the player on every board, so a later visit starts on the Kills tab with nothing left over.
        for (Board board : boards) {
            for (Hologram[] group : new Hologram[][]{board.lists, board.tabsOn, board.tabsOff}) {
                for (Hologram hologram : group) {
                    if (hologram != null) hologram.forceHideHologram(player);
                }
            }
        }
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) showAll(player);
        }, 10L);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) showAll(player);
        }, 10L);
    }
}
