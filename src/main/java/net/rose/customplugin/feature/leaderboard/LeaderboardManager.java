package net.rose.customplugin.feature.leaderboard;

import net.rose.customplugin.util.AsyncFiles;
import net.rose.customplugin.util.WorldFiles;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.object.ObjectContents;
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
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The floating leaderboard menu: a title, the page, ten ranked rows and three clickable lines (which board to show,
 * previous page, next page). Whatever a player looks at grows.
 *
 * <p>Every player near a board gets their own text displays, visible only to them, so page, board and hover are all
 * per player. While someone looks at a clickable line, a small invisible interaction entity (also only theirs) sits
 * just in front of their eyes to catch the click, so it works with an empty hand and from further than entity reach.
 *
 * <p>Board positions are saved in leaderboards.yml; no entity is persistent. The numbers come from
 * {@link LeaderboardStats}.
 */
public final class LeaderboardManager implements Listener {

    private static final int ROWS = 10;
    private static final int TITLE = 0;
    private static final int PAGE = 1;
    private static final int HINT = 2;
    private static final int FIRST_ROW = 3;
    private static final int MODE = FIRST_ROW + ROWS;
    private static final int PREVIOUS = MODE + 1;
    private static final int NEXT = PREVIOUS + 1;
    private static final int LINES = NEXT + 1;

    private static final double TEXT_HEIGHT = 0.25; // blocks per text line at scale 1
    private static final double HEIGHT = 4.5;
    private static final double HOVER_GROW = 1.3;
    private static final double VIEW_DISTANCE = 48;
    private static final double CLICK_DISTANCE = 12;
    private static final double BOX_DISTANCE = 1.0;
    private static final float BOX_SIZE = 0.3f;
    private static final double REACH = 12; // how close you stand to a board for /leaderboard remove and turn

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    /** A placed board. {@code base} holds its yaw and pitch, {@code roll} is the spin around the way it faces. */
    private static final class Board {
        private final int id;
        private final Location base;
        private float roll;

        Board(int id, Location base, float roll) {
            this.id = id;
            this.base = base;
            this.roll = roll;
        }

        int id() {
            return id;
        }

        Location base() {
            return base;
        }

        float roll() {
            return roll;
        }

        /** The same turn a display entity applies for this yaw and pitch, with the roll added. */
        Quaternionf rotation() {
            return new Quaternionf().rotationYXZ((float) Math.toRadians(-base.getYaw()),
                    (float) Math.toRadians(base.getPitch()), (float) Math.toRadians(roll));
        }
    }

    private static final class Choice {
        LeaderboardTab tab = LeaderboardTab.KILLS;
        int page;
    }

    private static final class View {
        final TextDisplay[] lines = new TextDisplay[LINES];
        int hovered = -1;
    }

    private final JavaPlugin plugin;
    private final LeaderboardStats stats = new LeaderboardStats();
    private final File file;
    private final FishingCatches catches;
    private final List<Board> boards = new ArrayList<>();
    private final Map<UUID, Choice> choices = new HashMap<>();
    private final Map<UUID, Map<Integer, View>> views = new HashMap<>(); // viewer -> board id -> their lines
    private final Map<UUID, Interaction> clickBoxes = new HashMap<>(); // viewer -> their click catcher
    private final Map<LeaderboardTab, List<LeaderboardStats.Entry>> rankings = new HashMap<>();
    private BukkitTask tickTask;
    private BukkitTask refreshTask;
    private boolean warnedNoStats;
    private volatile boolean loggedStats;
    private int ticks;

    public LeaderboardManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "leaderboards.yml");
        this.catches = new FishingCatches(plugin);
    }

    private double scale() {
        return Math.max(0.2, plugin.getConfig().getDouble("leaderboard.scale", 1.0));
    }

    /** How far the whole board floats above its saved spot, so the buttons aren't down in the grass. */
    private double lift() {
        return Math.max(0, plugin.getConfig().getDouble("leaderboard.height-offset", 1.2));
    }

    private int refreshSeconds() {
        return Math.max(5, plugin.getConfig().getInt("leaderboard.refresh-seconds", 30));
    }

    private int maxEntries() {
        return Math.max(ROWS, plugin.getConfig().getInt("leaderboard.max-entries", 100));
    }

    public void start() {
        load();
        catches.load();
        plugin.getServer().getPluginManager().registerEvents(catches, plugin);
        tickTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, 1L);
        long period = refreshSeconds() * 20L;
        refreshTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::refresh, 40L, period);
    }

    public void shutdown() {
        if (tickTask != null) tickTask.cancel();
        if (refreshTask != null) refreshTask.cancel();
        despawnAll();
    }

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
                    (float) b.getDouble("yaw"), (float) b.getDouble("pitch"));
            boards.add(new Board(id, base, (float) b.getDouble("roll")));
        }
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Board board : boards) {
            String path = "boards." + board.id() + ".";
            yaml.set(path + "world", board.base().getWorld().getName());
            yaml.set(path + "x", board.base().getX());
            yaml.set(path + "y", board.base().getY());
            yaml.set(path + "z", board.base().getZ());
            yaml.set(path + "yaw", (double) board.base().getYaw());
            yaml.set(path + "pitch", (double) board.base().getPitch());
            yaml.set(path + "roll", (double) board.roll());
        }
        AsyncFiles.write(plugin, file, yaml.saveToString());
    }

    /** Places a board 4 blocks in front of {@code player}, facing them. */
    public void place(Player player) {
        float facing = Math.round(player.getLocation().getYaw());
        double radians = Math.toRadians(facing);
        double x = Math.floor(player.getLocation().getX() - Math.sin(radians) * 4) + 0.5;
        double z = Math.floor(player.getLocation().getZ() + Math.cos(radians) * 4) + 0.5;
        double y = player.getLocation().getY() + 0.1;

        int id = 1;
        for (Board board : boards) id = Math.max(id, board.id() + 1);
        boards.add(new Board(id, new Location(player.getWorld(), x, y, z, wrap(facing + 180f), 0f), 0f));
        save();
    }

    /** The centre of the menu, which it rotates around. */
    private Location middle(Board board) {
        return board.base().clone().add(0, lift() + HEIGHT * scale() / 2, 0);
    }

    /** Brings an angle into -180 to 180. */
    private static float wrap(float degrees) {
        float wrapped = degrees % 360f;
        if (wrapped >= 180f) wrapped -= 360f;
        if (wrapped < -180f) wrapped += 360f;
        return wrapped;
    }

    private Board nearest(Location at) {
        Board best = null;
        double bestDistance = REACH * REACH;
        for (Board board : boards) {
            if (!board.base().getWorld().equals(at.getWorld())) continue;
            double distance = middle(board).distanceSquared(at);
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
        despawnAll();
        boards.remove(board);
        save();
        return true;
    }

    /** Turns the closest board round, in case it faces the wrong way. */
    public boolean turnNearest(Location at) {
        Board board = nearest(at);
        if (board == null) return false;
        despawnAll();
        board.base().setYaw(wrap(board.base().getYaw() + 180f));
        save();
        return true;
    }

    /**
     * Picks the board a command means: the one with {@code id} if given, else the only board if there is just one,
     * else the closest one to {@code near} (within 12 blocks). Null when nothing fits.
     */
    private Board select(Integer id, Location near) {
        if (id != null) {
            for (Board board : boards) {
                if (board.id() == id) return board;
            }
            return null;
        }
        if (boards.size() == 1) return boards.get(0);
        return near == null ? null : nearest(near);
    }

    /** Snaps a board to the middle of the block it stands on and to the nearest compass direction, upright. Returns its id, or -1. */
    public int center(Integer id, Location near) {
        Board board = select(id, near);
        if (board == null) return -1;
        despawnAll();
        Location base = board.base();
        base.setX(Math.floor(base.getX()) + 0.5);
        base.setZ(Math.floor(base.getZ()) + 0.5);
        base.setYaw(wrap(Math.round(base.getYaw() / 90f) * 90f));
        base.setPitch(0f);
        board.roll = 0f;
        save();
        return board.id();
    }

    /**
     * Sets a board's angles in degrees. A null angle is left as it is, and a relative one is added to the current value.
     * Returns its id, or -1.
     */
    public int rotate(Integer id, Location near, Float yaw, Float pitch, Float roll,
                      boolean relativeYaw, boolean relativePitch, boolean relativeRoll) {
        Board board = select(id, near);
        if (board == null) return -1;
        despawnAll();
        Location base = board.base();
        if (yaw != null) base.setYaw(wrap(relativeYaw ? base.getYaw() + yaw : yaw));
        if (pitch != null) base.setPitch(wrap(relativePitch ? base.getPitch() + pitch : pitch));
        if (roll != null) board.roll = wrap(relativeRoll ? board.roll + roll : roll);
        save();
        return board.id();
    }

    /** Points a board straight at {@code eye}, tilting it up or down as needed. Returns its id, or -1. */
    public int face(Integer id, Location eye) {
        Board board = select(id, eye);
        if (board == null || !board.base().getWorld().equals(eye.getWorld())) return -1;
        Vector towards = eye.toVector().subtract(middle(board).toVector());
        if (towards.lengthSquared() < 0.01) return -1;
        despawnAll();
        Location angles = new Location(eye.getWorld(), 0, 0, 0).setDirection(towards);
        board.base().setYaw(wrap(angles.getYaw()));
        board.base().setPitch(wrap(angles.getPitch()));
        board.roll = 0f;
        save();
        return board.id();
    }

    /** Moves a board to {@code target} (world included), keeping the way it faces. Returns its id, or -1. */
    public int moveTo(Integer id, Location near, Location target) {
        Board board = select(id, near);
        if (board == null) return -1;
        despawnAll();
        Location base = board.base();
        base.setWorld(target.getWorld());
        base.setX(target.getX());
        base.setY(target.getY());
        base.setZ(target.getZ());
        save();
        return board.id();
    }

    /** The world of the board {@code id} (or the only board), for console moves. Null when there is no such board. */
    public World worldOf(Integer id) {
        Board board = select(id, null);
        return board == null ? null : board.base().getWorld();
    }

    public List<String> ids() {
        List<String> ids = new ArrayList<>();
        for (Board board : boards) ids.add(String.valueOf(board.id()));
        return ids;
    }

    public int count() {
        return boards.size();
    }

    public List<String> describe() {
        List<String> lines = new ArrayList<>();
        for (Board board : boards) {
            lines.add("#" + board.id() + " " + board.base().getWorld().getName() + " "
                    + board.base().getBlockX() + " " + board.base().getBlockY() + " " + board.base().getBlockZ()
                    + " (yaw " + Math.round(board.base().getYaw()) + ", pitch " + Math.round(board.base().getPitch())
                    + ", roll " + Math.round(board.roll()) + ")");
        }
        return lines;
    }

    private void tick() {
        boolean checkViews = ticks++ % 10 == 0;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (checkViews) updateViews(player);
            updateHover(player);
        }
    }

    private boolean inRange(Player player, Board board) {
        Location base = board.base();
        return player.getWorld().equals(base.getWorld())
                && player.getLocation().distanceSquared(base) <= VIEW_DISTANCE * VIEW_DISTANCE
                && base.getWorld().isChunkLoaded(base.getBlockX() >> 4, base.getBlockZ() >> 4);
    }

    private void updateViews(Player player) {
        Map<Integer, View> mine = views.computeIfAbsent(player.getUniqueId(), id -> new HashMap<>());
        for (Board board : boards) {
            View view = mine.get(board.id());
            if (!inRange(player, board)) {
                if (view != null) remove(mine.remove(board.id()));
                continue;
            }
            if (view != null && intact(view)) continue;
            if (view != null) remove(view);
            view = create(player, board);
            mine.put(board.id(), view);
            write(player, view);
        }
    }

    private static boolean intact(View view) {
        for (TextDisplay line : view.lines) {
            if (line == null || !line.isValid()) return false;
        }
        return true;
    }

    /** Height of a line above the board's base, at scale 1. */
    private static double height(int line) {
        return switch (line) {
            case TITLE -> 4.25;
            case PAGE -> 4.01;
            case HINT -> 3.77;
            case MODE -> 0.80;
            case PREVIOUS -> 0.42;
            case NEXT -> 0.04;
            default -> 3.40 - (line - FIRST_ROW) * 0.25;
        };
    }

    private static double size(int line) {
        if (line == TITLE) return 1.0;
        if (line == PAGE || line == HINT) return 0.8;
        if (line >= MODE) return 1.15;
        return 0.9;
    }

    private static double halfWidth(int line) {
        return line >= MODE ? 1.3 : 2.4;
    }

    private View create(Player player, Board board) {
        View view = new View();
        double s = scale();
        Quaternionf rotation = board.rotation();
        for (int i = 0; i < LINES; i++) {
            int line = i;
            Vector3f offset = rotation.transform(new Vector3f(0f, (float) ((height(line) - HEIGHT / 2) * s), 0f));
            Location at = middle(board).add(offset.x, offset.y, offset.z);
            at.setYaw(0f);
            at.setPitch(0f);
            view.lines[line] = board.base().getWorld().spawn(at, TextDisplay.class, display -> {
                display.setVisibleByDefault(false);
                display.setPersistent(false);
                display.setBillboard(Display.Billboard.FIXED);
                display.setAlignment(TextDisplay.TextAlignment.CENTER);
                display.setDefaultBackground(false);
                display.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                display.setShadowed(true);
                display.setLineWidth(1000);
                display.setBrightness(new Display.Brightness(15, 15));
                display.setTransformation(transformation(board, line, false));
            });
            player.showEntity(plugin, view.lines[line]);
        }
        return view;
    }

    private Transformation transformation(Board board, int line, boolean hovered) {
        double s = scale();
        float size = (float) (size(line) * s * (hovered ? HOVER_GROW : 1.0));
        float drop = hovered ? (float) (-(HOVER_GROW - 1.0) * size(line) * s * TEXT_HEIGHT / 2) : 0f; // grow from the middle
        Quaternionf rotation = board.rotation();
        return new Transformation(rotation.transform(new Vector3f(0f, drop, 0f)), rotation,
                new Vector3f(size, size, size), new Quaternionf());
    }

    private Choice choice(Player player) {
        return choices.computeIfAbsent(player.getUniqueId(), id -> new Choice());
    }

    private int pages(LeaderboardTab tab) {
        List<LeaderboardStats.Entry> ranking = rankings.get(tab);
        if (ranking == null || ranking.isEmpty()) return 1;
        return (ranking.size() + ROWS - 1) / ROWS;
    }

    /** Puts the text for this player's board and page on their lines. */
    private void write(Player player, View view) {
        Choice choice = choice(player);
        LeaderboardTab tab = choice.tab;
        int pages = pages(tab);
        choice.page = Math.min(choice.page, pages - 1);
        String color = tab.color();

        set(view, TITLE, MINI.deserialize("<bold><gold>\u2694 Top " + tab.label() + " \u2694"));
        set(view, PAGE, MINI.deserialize("<white>Page " + (choice.page + 1) + "/" + pages));
        set(view, HINT, MINI.deserialize("<gray>Click a button to browse"));

        List<LeaderboardStats.Entry> ranking = rankings.get(tab);
        for (int row = 0; row < ROWS; row++) {
            int index = choice.page * ROWS + row;
            Component text = Component.empty();
            if (ranking != null && index < ranking.size()) {
                text = row(tab, index, ranking.get(index));
            } else if (row == 0) {
                text = MINI.deserialize(ranking == null ? "<gray>Loading..." : "<gray>Nobody yet");
            }
            set(view, FIRST_ROW + row, text);
        }

        set(view, MODE, MINI.deserialize("<bold><gold>Leaderboard: </bold><" + color + ">" + tab.label()));
        set(view, PREVIOUS, MINI.deserialize("<bold><red>\u2190 Previous Page"));
        set(view, NEXT, MINI.deserialize("<bold><green>Next Page \u2192"));
    }

    private static void set(View view, int line, Component text) {
        TextDisplay display = view.lines[line];
        if (display != null && display.isValid()) display.text(text);
    }

    private Component row(LeaderboardTab tab, int index, LeaderboardStats.Entry entry) {
        String rank = switch (index) {
            case 0 -> "<gold>";
            case 1 -> "<#c0c0c0>";
            case 2 -> "<#cd7f32>";
            default -> "<gray>";
        };
        String value = tab == LeaderboardTab.PLAYTIME
                ? LeaderboardStats.duration(entry.value())
                : String.valueOf(entry.value());

        return Component.text()
                .append(MINI.deserialize(rank + "#" + (index + 1) + " "))
                .append(Component.object(ObjectContents.playerHead(entry.id())))
                .append(MINI.deserialize(" <white>" + entry.name() + " <gray>\u00bb <gold>" + value))
                .build();
    }

    /** The line of {@code board} that {@code player} is looking at, or -1. Only rows and buttons count. */
    private int lookedAt(Player player, Board board) {
        Location base = board.base();
        if (!player.getWorld().equals(base.getWorld())) return -1;
        Quaternionf rotation = board.rotation();
        Vector normal = axis(rotation, 0f, 0f, 1f);
        Vector right = axis(rotation, 1f, 0f, 0f);
        Vector up = axis(rotation, 0f, 1f, 0f);

        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection();
        Vector offset = eye.toVector().subtract(middle(board).toVector());
        double front = offset.dot(normal);
        double approach = direction.dot(normal);
        if (front <= 0 || approach >= -0.0001) return -1;
        double distance = -front / approach;
        if (distance > CLICK_DISTANCE) return -1;

        Vector point = offset.add(direction.multiply(distance));
        double s = scale();
        double across = Math.abs(point.dot(right));
        double along = point.dot(up) + HEIGHT * s / 2; // measured up the board from its bottom edge
        for (int line = FIRST_ROW; line < LINES; line++) {
            double bottom = height(line) * s;
            double top = bottom + TEXT_HEIGHT * size(line) * s;
            if (along >= bottom && along <= top && across <= halfWidth(line) * s) return line;
        }
        return -1;
    }

    private static Vector axis(Quaternionf rotation, float x, float y, float z) {
        Vector3f turned = rotation.transform(new Vector3f(x, y, z));
        return new Vector(turned.x, turned.y, turned.z);
    }

    private void updateHover(Player player) {
        Map<Integer, View> mine = views.get(player.getUniqueId());
        boolean onButton = false;
        if (mine != null) {
            for (Board board : boards) {
                View view = mine.get(board.id());
                if (view == null) continue;
                int line = lookedAt(player, board);
                if (line >= MODE) onButton = true;
                if (line == view.hovered) continue;
                grow(board, view, view.hovered, false);
                grow(board, view, line, true);
                view.hovered = line;
            }
        }
        if (onButton) placeClickBox(player);
        else removeClickBox(player.getUniqueId());
    }

    private void grow(Board board, View view, int line, boolean hovered) {
        if (line < 0) return;
        TextDisplay display = view.lines[line];
        if (display == null || !display.isValid()) return;
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(3);
        display.setTransformation(transformation(board, line, hovered));
    }

    private void placeClickBox(Player player) {
        Location eye = player.getEyeLocation();
        Location at = eye.clone().add(eye.getDirection().multiply(BOX_DISTANCE)).subtract(0, BOX_SIZE / 2, 0);
        at.setYaw(0f);
        at.setPitch(0f);

        Interaction box = clickBoxes.get(player.getUniqueId());
        if (box != null && box.isValid() && box.getWorld().equals(at.getWorld())) {
            box.teleport(at);
            return;
        }
        removeClickBox(player.getUniqueId());
        Interaction made = at.getWorld().spawn(at, Interaction.class, entity -> {
            entity.setVisibleByDefault(false);
            entity.setPersistent(false);
            entity.setInteractionWidth(BOX_SIZE);
            entity.setInteractionHeight(BOX_SIZE);
            entity.setResponsive(true);
        });
        player.showEntity(plugin, made);
        clickBoxes.put(player.getUniqueId(), made);
    }

    private void removeClickBox(UUID viewer) {
        Interaction box = clickBoxes.remove(viewer);
        if (box != null) box.remove();
    }

    private static void remove(View view) {
        for (TextDisplay line : view.lines) {
            if (line != null) line.remove();
        }
    }

    private void despawnAll() {
        for (Map<Integer, View> mine : views.values()) mine.values().forEach(LeaderboardManager::remove);
        views.clear();
        for (Iterator<Interaction> boxes = clickBoxes.values().iterator(); boxes.hasNext(); ) {
            boxes.next().remove();
            boxes.remove();
        }
    }

    private void click(Player player) {
        Map<Integer, View> mine = views.get(player.getUniqueId());
        if (mine == null) return;
        for (Board board : boards) {
            if (!mine.containsKey(board.id())) continue;
            int line = lookedAt(player, board);
            if (line < MODE) continue;

            Choice choice = choice(player);
            if (line == MODE) {
                LeaderboardTab[] tabs = LeaderboardTab.values();
                choice.tab = tabs[(choice.tab.ordinal() + 1) % tabs.length];
                choice.page = 0;
            } else {
                int pages = pages(choice.tab);
                choice.page = Math.floorMod(choice.page + (line == NEXT ? 1 : -1), pages);
            }
            for (View view : mine.values()) write(player, view);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.4f);
            return;
        }
    }

    private File statsFolder() {
        List<World> worlds = Bukkit.getWorlds();
        if (worlds.isEmpty()) return null;
        File root = WorldFiles.root(worlds.get(0).getWorldFolder());
        for (String relative : new String[]{"players/stats", "stats"}) { // newer layout first
            File folder = new File(root, relative);
            String[] saved = folder.list((dir, name) -> name.endsWith(".json"));
            if (saved != null && saved.length > 0) return folder;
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
            if (!loggedStats && folder != null) {
                loggedStats = true;
                plugin.getLogger().info("Leaderboard: loaded saved stats for " + result.size() + " players from "
                        + folder.getAbsolutePath());
            }
            try {
                Bukkit.getScheduler().runTask(plugin, () -> publish(result));
            } catch (RuntimeException ignored) {
                // the plugin is shutting down
            }
        });
    }

    /** Rebuilds every player's lines and re-reads the numbers (for /leaderboard refresh). */
    public void respawnAll() {
        despawnAll();
        refresh();
    }

    private void publish(Map<UUID, long[]> fromFiles) {
        Map<UUID, long[]> all = new HashMap<>(fromFiles);
        for (Player player : Bukkit.getOnlinePlayers()) all.put(player.getUniqueId(), LeaderboardStats.live(player));

        catches.all().forEach((id, count) -> all.computeIfAbsent(id, key -> new long[4])[LeaderboardStats.FISHING] = count);

        int size = maxEntries();
        rankings.put(LeaderboardTab.KILLS, stats.top(all, LeaderboardStats.KILLS, size));
        rankings.put(LeaderboardTab.PLAYTIME, stats.top(all, LeaderboardStats.PLAY_TICKS, size));
        rankings.put(LeaderboardTab.DEATHS, stats.top(all, LeaderboardStats.DEATHS, size));
        rankings.put(LeaderboardTab.FISHING, stats.top(all, LeaderboardStats.FISHING, size));

        for (Player player : Bukkit.getOnlinePlayers()) {
            Map<Integer, View> mine = views.get(player.getUniqueId());
            if (mine == null) continue;
            for (View view : mine.values()) write(player, view);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onRightClick(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Interaction box)) return;
        if (!box.equals(clickBoxes.get(event.getPlayer().getUniqueId()))) return;
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return; // the event fires once per hand
        click(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onLeftClick(PrePlayerAttackEntityEvent event) {
        Entity clicked = event.getAttacked();
        if (!clicked.equals(clickBoxes.get(event.getPlayer().getUniqueId()))) return;
        event.setCancelled(true);
        click(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        choices.remove(id);
        Map<Integer, View> mine = views.remove(id);
        if (mine != null) mine.values().forEach(LeaderboardManager::remove);
        removeClickBox(id);
    }
}
