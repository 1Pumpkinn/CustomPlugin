package net.rose.customPlugin.events.capture;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.rose.customPlugin.events.EventLocations;
import net.rose.customPlugin.events.ServerEvent;
import net.rose.customPlugin.util.WeaponRewards;
import net.rose.customPlugin.weapon.killtoken.KillToken;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Capture the point: a circle appears at a spot announced in chat, with its prize (a tier {@code reward.tier-weapon}
 * weapon, picked when the point appears) floating above it. Every second a player is in the circle adds one second to
 * their own time, nobody has to be alone and nothing drains or resets: the first player whose time reaches
 * {@code capture-seconds} wins the prize (into their inventory, then their crafting grid, then the floor). The point
 * appears between {@code min-spawn-distance} and {@code max-spawn-distance} blocks from the world spawn. If nobody gets
 * there within {@code duration-minutes} the event ends.
 *
 * <p>Cheating by height: the ring follows the ground, so it has a highest and a lowest particle. Only a player whose
 * feet are between those two (give or take a little headroom) counts, and while the point is up nobody can break,
 * place or pour blocks inside the circle, so nobody can dig down into it or build up over it.
 *
 * <p>Everything is read from {@code events.capture-point} in config.yml. Nothing is saved: a restart removes the point.
 */
public final class CapturePoint implements ServerEvent, Listener {

    private static final String PATH = "events.capture-point.";
    /**
     * A player counts when their feet are between this far below the lowest ring particle and this far above the
     * highest one (a jump is about 1.25 blocks).
     */
    private static final double BAND_BELOW = 0.6;
    private static final double BAND_ABOVE = 2.0;
    private static final double BAR_RANGE = 64.0; // players this close see the capture bar
    /**
     * Height of the floating prize above the point and its size. Every {@code PRIZE_TURN_TICKS} (the rate the ring is
     * drawn at) it is given a target {@code PRIZE_SPIN} degrees further on and the client glides there
     * (interpolation), so it is smooth. The steps are small because the display is also moved to keep the model's
     * center on its axis, and the client moves in a straight line between the two.
     */
    private static final double PRIZE_HEIGHT = 2.6;
    private static final float PRIZE_SCALE = 1.6f;
    private static final float PRIZE_SPIN = 20f;
    private static final int PRIZE_TURN_TICKS = 5;
    /** How far from the point's height a ring particle may be lifted or dropped to follow the ground. */
    private static final int RING_REACH = 6;

    private final JavaPlugin plugin;
    private final EventLocations locations;
    private final WeaponRewards rewards;
    private final KillToken killToken;

    private boolean starting;
    private Point point;

    /** Everything one running point is made of. */
    private static final class Point {
        private final World world;
        private final Location center;
        private final double radius;
        private final int captureSeconds;
        private BossBar bar;
        private TextDisplay label;
        /** The weapon that is won, floating above the point, and the very item the winner is given. */
        private ItemDisplay prizeDisplay;
        private ItemStack prizeWeapon;
        private float spin;
        /** Where the weapon model's visual center is, so it turns on its own axis (see {@link ModelPivot}). */
        private Vector3f pivot = new Vector3f();
        private BukkitTask logic;
        private BukkitTask visuals;
        private BukkitTask timeout;
        /** Seconds each player has spent in the circle. */
        private final Map<UUID, Integer> seconds = new HashMap<>();
        private UUID leader;
        private String leaderName = "";
        private int leaderSeconds;
        private boolean occupied;
        /** Height of the lowest and the highest ring particle, refreshed every time the ring is drawn. */
        private double bottomY;
        private double topY;
        private final Set<UUID> viewers = new HashSet<>();

        private Point(World world, Location center, double radius, int captureSeconds) {
            this.world = world;
            this.center = center;
            this.radius = radius;
            this.captureSeconds = captureSeconds;
            this.bottomY = center.getY();
            this.topY = center.getY();
        }
    }

    public CapturePoint(JavaPlugin plugin, EventLocations locations, WeaponRewards rewards, KillToken killToken) {
        this.plugin = plugin;
        this.locations = locations;
        this.rewards = rewards;
        this.killToken = killToken;
    }

    @Override
    public String id() {
        return "capture";
    }

    @Override
    public String displayName() {
        return "Capture the Point";
    }

    @Override
    public String configKey() {
        return "capture-point";
    }

    @Override
    public boolean isActive() {
        return point != null || starting;
    }

    @Override
    public String status() {
        if (point == null) return starting ? "finding a spot" : "not running";
        Location at = point.center;
        return "at " + at.getBlockX() + ", " + at.getBlockY() + ", " + at.getBlockZ()
                + (point.leader == null ? ", nobody has any time yet" : ", " + point.leaderName + " leads with "
                + format(point.leaderSeconds) + " / " + format(point.captureSeconds));
    }

    @Override
    public void start(Location at, Consumer<String> reply) {
        if (isActive()) {
            reply.accept("A capture point is already running (" + status() + ").");
            return;
        }
        if (at != null) {
            launch(at);
            reply.accept("Capture point started at " + at.getBlockX() + ", " + at.getBlockZ() + ".");
            return;
        }
        starting = true;
        // Within this many blocks of the world spawn (not all the way out like the supply drop).
        double min = plugin.getConfig().getDouble(PATH + "min-spawn-distance", 80);
        double max = plugin.getConfig().getDouble(PATH + "max-spawn-distance", 500);
        locations.pick(min, max, spot -> {
            starting = false;
            if (spot == null) {
                reply.accept("Could not find a good spot for the capture point, try again.");
                return;
            }
            if (point != null) {
                reply.accept("A capture point is already running (" + status() + ").");
                return;
            }
            launch(spot);
            reply.accept("Capture point started at " + spot.getBlockX() + ", " + spot.getBlockZ() + ".");
        });
    }

    @Override
    public void stop() {
        if (point != null) clear(point);
        starting = false;
    }

    // ------------------------------------------------------------------ Running

    private void launch(Location center) {
        World world = center.getWorld();
        double radius = Math.max(2, plugin.getConfig().getDouble(PATH + "radius", 6));
        int seconds = Math.max(5, plugin.getConfig().getInt(PATH + "capture-seconds", 300));
        Point made = new Point(world, center.clone(), radius, seconds);
        this.point = made;

        made.bar = BossBar.bossBar(Component.text("Capture Point", NamedTextColor.WHITE), 0f,
                BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);

        // What the winner gets is picked now, so it can float above the point for everyone to see.
        int tier = plugin.getConfig().getInt(PATH + "reward.tier-weapon", 1);
        int tokens = Math.max(0, plugin.getConfig().getInt(PATH + "reward.kill-tokens", 0));
        if (tier > 0) made.prizeWeapon = rewards.randomWeapon(tier, null);

        Component reward = Component.empty();
        if (made.prizeWeapon != null) {
            Component name = made.prizeWeapon.getItemMeta().displayName();
            reward = name != null ? name : Component.text("Weapon", NamedTextColor.WHITE);
        }
        if (tokens > 0) {
            reward = reward.append(Component.text(made.prizeWeapon != null ? " + " : "", NamedTextColor.GRAY))
                    .append(Component.text(tokens + " Kill Tokens", NamedTextColor.RED));
        }
        Component labelText = LegacyComponentSerializer.legacyAmpersand().deserialize("&b&lCapture Point");
        if (made.prizeWeapon != null || tokens > 0) {
            labelText = labelText.append(Component.newline()).append(Component.text("Reward: ", NamedTextColor.GRAY)).append(reward);
        }
        labelText = labelText.append(Component.newline())
                .append(Component.text("Stay " + format(seconds) + " in the circle to win", NamedTextColor.GRAY));
        final Component finalLabel = labelText;
        made.label = world.spawn(center.clone().add(0, PRIZE_HEIGHT + 1.5, 0), TextDisplay.class, text -> {
            text.text(finalLabel);
            text.setBillboard(Display.Billboard.CENTER);
            text.setSeeThrough(false);
            text.setPersistent(false);
            text.setInvulnerable(true);
            text.setGravity(false);
        });
        if (made.prizeWeapon != null) {
            ItemStack shown = made.prizeWeapon.clone();
            made.pivot = ModelPivot.find(plugin, shown.getItemMeta().getItemModel());
            made.prizeDisplay = world.spawn(center.clone().add(0, PRIZE_HEIGHT, 0), ItemDisplay.class, display -> {
                display.setItemStack(shown);
                display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                display.setBillboard(Display.Billboard.FIXED);
                display.setTeleportDuration(0);
                display.setTransformation(prizeTransformation(made.pivot, 0f));
                display.setInterpolationDuration(PRIZE_TURN_TICKS);
                display.setInterpolationDelay(0);
                display.setPersistent(false);
                display.setInvulnerable(true);
                display.setGravity(false);
            });
        }

        announce("A capture point has appeared" + where(center) + "! Every second you spend in the circle counts, the first player to reach "
                + format(seconds) + " wins.");
        for (Player player : world.getPlayers()) player.playSound(player.getLocation(), Sound.EVENT_RAID_HORN, 1f, 1f);

        made.logic = new BukkitRunnable() {
            @Override
            public void run() {
                if (point != made) {
                    cancel();
                    return;
                }
                tick(made);
            }
        }.runTaskTimer(plugin, 20L, 20L);

        made.visuals = new BukkitRunnable() {
            @Override
            public void run() {
                if (point != made) {
                    cancel();
                    return;
                }
                draw(made);
            }
        }.runTaskTimer(plugin, 0L, 5L);

        long timeoutTicks = (long) (Math.max(1, plugin.getConfig().getDouble(PATH + "duration-minutes", 15)) * 60 * 20);
        made.timeout = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (point != made) return;
            announce("Nobody captured the point in time. It is gone.");
            clear(made);
        }, timeoutTicks);
    }

    /** Once a second: everyone who is really in the circle gets one more second, then the bar and the winner. */
    private void tick(Point made) {
        List<Player> counting = new ArrayList<>();
        for (Player player : made.world.getPlayers()) {
            GameMode mode = player.getGameMode();
            if (player.isDead() || mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR) continue;
            Location at = player.getLocation();
            if (!isInside(made, at)) continue;
            if (!inBand(made, at.getY())) {
                // Below the lowest ring particle (dug or fell into a hole) or above the highest one (built up, flying).
                player.sendActionBar(Component.text("You have to be on the ground inside the ring to capture",
                        NamedTextColor.RED));
                continue;
            }
            if (isCovered(made, at)) {
                player.sendActionBar(Component.text("You can't capture from underground, get back on the surface",
                        NamedTextColor.RED));
                continue;
            }
            counting.add(player);
        }

        made.occupied = !counting.isEmpty();
        Player winner = null;
        for (Player player : counting) {
            int time = made.seconds.merge(player.getUniqueId(), 1, Integer::sum);
            if (time > made.leaderSeconds) {
                made.leader = player.getUniqueId();
                made.leaderName = player.getName();
                made.leaderSeconds = time;
            }
            player.sendActionBar(Component.text("Capture time " + format(time) + " / " + format(made.captureSeconds),
                    NamedTextColor.GREEN));
            if (winner == null && time >= made.captureSeconds) winner = player;
        }

        updateBar(made);
        if (winner != null) captured(made, winner);
    }

    private void updateBar(Point made) {
        String name = made.leader == null
                ? "Capture Point"
                : made.leaderName + " leads - " + format(made.leaderSeconds) + " / " + format(made.captureSeconds);
        made.bar.name(Component.text(name, NamedTextColor.WHITE));
        made.bar.color(made.occupied ? BossBar.Color.GREEN : BossBar.Color.WHITE);
        made.bar.progress(Math.max(0f, Math.min(1f, (float) made.leaderSeconds / made.captureSeconds)));

        // Only players near the point see the bar.
        for (Player player : Bukkit.getOnlinePlayers()) {
            boolean near = player.getWorld().equals(made.world)
                    && player.getLocation().distanceSquared(made.center) <= BAR_RANGE * BAR_RANGE;
            boolean showing = made.viewers.contains(player.getUniqueId());
            if (near && !showing) {
                player.showBossBar(made.bar);
                made.viewers.add(player.getUniqueId());
            } else if (!near && showing) {
                player.hideBossBar(made.bar);
                made.viewers.remove(player.getUniqueId());
            }
        }
    }

    /** Inside the circle, looking down from above: the height is checked separately, see {@link #inBand}. */
    private static boolean isInside(Point made, Location at) {
        double dx = at.getX() - made.center.getX();
        double dz = at.getZ() - made.center.getZ();
        return dx * dx + dz * dz <= made.radius * made.radius;
    }

    /** Feet between the lowest and the highest ring particle (with a little room, see {@link #BAND_BELOW}). */
    private static boolean inBand(Point made, double feetY) {
        return feetY >= made.bottomY - BAND_BELOW && feetY <= made.topY + BAND_ABOVE;
    }

    /** Blocks overhead (tunnelled under the point): such a player is hiding, not capturing. */
    private boolean isCovered(Point made, Location at) {
        int highest = made.world.getHighestBlockYAt(at.getBlockX(), at.getBlockZ(), HeightMap.MOTION_BLOCKING_NO_LEAVES);
        return highest > at.getBlockY() + 1; // something solid sits above their head
    }

    /** The ring on the ground (white when nobody is in it, green when someone is) and a beam in the middle. */
    private void draw(Point made) {
        // Spin with interpolation: a new target every draw, the client slides to it. Re-teleporting the display (what
        // this used to do) is what made it jitter.
        if (made.prizeDisplay != null && made.prizeDisplay.isValid()) {
            made.spin += PRIZE_SPIN; // never wrapped: a bigger angle is the same turn and keeps the spin going one way
            made.prizeDisplay.setTransformation(prizeTransformation(made.pivot, made.spin));
            made.prizeDisplay.setInterpolationDelay(0);
            made.prizeDisplay.setInterpolationDuration(PRIZE_TURN_TICKS);
        }
        Color color = made.occupied ? Color.LIME : Color.WHITE;
        Particle.DustOptions dust = new Particle.DustOptions(color, 1.6f);
        int points = (int) Math.max(24, made.radius * 6);
        double lowest = Double.POSITIVE_INFINITY;
        double highest = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < points; i++) {
            double angle = 2 * Math.PI * i / points;
            double x = made.center.getX() + Math.cos(angle) * made.radius;
            double z = made.center.getZ() + Math.sin(angle) * made.radius;
            // Follow the ground: lifted over a wall or a bump, dropped into a dip, never drawn inside a block.
            double y = groundY(made, x, z);
            if (Double.isNaN(y)) continue;
            double particleY = y + 0.3;
            lowest = Math.min(lowest, particleY);
            highest = Math.max(highest, particleY);
            made.world.spawnParticle(Particle.DUST, x, particleY, z, 1, 0, 0, 0, 0, dust, true);
        }
        // The height a player has to be at: from the lowest particle of the ring to the highest one.
        if (lowest <= highest) {
            made.bottomY = lowest;
            made.topY = highest;
        }
        for (double dy = 0; dy < 30; dy += 2) {
            double y = made.center.getY() + dy;
            if (!made.world.getBlockAt(made.center.getBlockX(), (int) Math.floor(y), made.center.getBlockZ()).isPassable()) {
                continue; // an overhang above the point: the beam does not go through it
            }
            made.world.spawnParticle(Particle.DUST, made.center.getX(), y, made.center.getZ(),
                    1, 0.05, 0, 0.05, 0, dust, true);
        }
    }

    /**
     * Where the ring should be drawn in the column x, z: the top of the ground nearest the point's own height. A
     * solid block at that height (a wall, a hill) lifts it up above the block; open air drops it down to the ground.
     * NaN if the column is not loaded or has no free spot nearby (a tunnel, a cliff face).
     */
    private double groundY(Point made, double x, double z) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        if (!made.world.isChunkLoaded(bx >> 4, bz >> 4)) return Double.NaN;

        int base = made.center.getBlockY();
        int y = base;
        if (!made.world.getBlockAt(bx, y, bz).isPassable()) {
            // Inside something solid: climb until there is room for the particle.
            int top = base + RING_REACH;
            while (y <= top && !made.world.getBlockAt(bx, y, bz).isPassable()) y++;
            if (y > top) return Double.NaN;
        } else {
            // Open air: come down to the ground, but no further than the reach.
            int bottom = base - RING_REACH;
            while (y > bottom && made.world.getBlockAt(bx, y - 1, bz).isPassable()) y--;
        }
        return y;
    }

    /**
     * The prize turned {@code degrees} around the up axis, moved so that the model's own center ({@code pivot}) stays
     * on the axis instead of the model swinging around the display's origin like a moon.
     */
    private static Transformation prizeTransformation(Vector3f pivot, float degrees) {
        AxisAngle4f turn = new AxisAngle4f((float) Math.toRadians(degrees), 0f, 1f, 0f);
        Vector3f offset = new Vector3f(pivot).mul(PRIZE_SCALE);
        new Quaternionf(turn).transform(offset);
        offset.negate();
        return new Transformation(offset, turn, new Vector3f(PRIZE_SCALE, PRIZE_SCALE, PRIZE_SCALE), new AxisAngle4f());
    }

    private void captured(Point made, Player winner) {
        announce(winner.getName() + " captured the point!");
        // Quiet on purpose: a volume above 1 only widens how far it carries, and the old 2f was far too loud.
        float volume = (float) Math.max(0, Math.min(1, plugin.getConfig().getDouble(PATH + "finish-sound-volume", 0.3)));
        if (volume > 0) made.world.playSound(made.center, Sound.UI_TOAST_CHALLENGE_COMPLETE, volume, 1f);

        int tokens = Math.max(0, plugin.getConfig().getInt(PATH + "reward.kill-tokens", 0));
        List<ItemStack> tokenStacks = new ArrayList<>();
        while (tokens > 0) {
            int stack = Math.min(tokens, 64);
            tokenStacks.add(killToken.create(stack));
            tokens -= stack;
        }
        WeaponRewards.give(winner, tokenStacks);
        // The weapon never ends up lost: inventory, then the crafting grid, then the floor.
        if (made.prizeWeapon != null) WeaponRewards.giveOrCraftingGrid(winner, made.prizeWeapon.clone());
        winner.sendMessage(Component.text("You captured the point and got your reward!", NamedTextColor.GREEN));
        clear(made);
    }

    // ------------------------------------------------------------------ No digging, no building

    /** While the point is up, nothing inside its circle (at any height) can be broken: no digging down into it. */
    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (frozen(event.getPlayer(), event.getBlock())) {
            event.setCancelled(true);
            warn(event.getPlayer());
        }
    }

    /** ...and nothing can be placed in it: no building up over the point or walling yourself in. */
    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (frozen(event.getPlayer(), event.getBlockPlaced())) {
            event.setCancelled(true);
            warn(event.getPlayer());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent event) {
        if (frozen(event.getPlayer(), event.getBlock())) {
            event.setCancelled(true);
            warn(event.getPlayer());
        }
    }

    private boolean frozen(Player player, Block block) {
        Point made = point;
        if (made == null || !block.getWorld().equals(made.world)) return false;
        if (player.getGameMode() == GameMode.CREATIVE) return false; // admins can still work on it
        double dx = block.getX() + 0.5 - made.center.getX();
        double dz = block.getZ() + 0.5 - made.center.getZ();
        double reach = made.radius + 0.5; // the blocks the ring is drawn over count too
        return dx * dx + dz * dz <= reach * reach;
    }

    private static void warn(Player player) {
        player.sendActionBar(Component.text("You can't dig or build on the capture point", NamedTextColor.RED));
    }

    // ------------------------------------------------------------------ Misc

    /** 300 -> "5:00". */
    private static String format(int seconds) {
        return (seconds / 60) + ":" + String.format("%02d", seconds % 60);
    }

    private String where(Location at) {
        if (!plugin.getConfig().getBoolean(PATH + "announce-coordinates", true)) return "";
        return " at " + at.getBlockX() + ", " + at.getBlockY() + ", " + at.getBlockZ();
    }

    private void announce(String message) {
        plugin.getServer().broadcast(Component.text("[Capture Point] ", NamedTextColor.AQUA)
                .append(Component.text(message, NamedTextColor.WHITE)));
    }

    private void clear(Point made) {
        for (BukkitTask task : new BukkitTask[]{made.logic, made.visuals, made.timeout}) {
            if (task != null) task.cancel();
        }
        for (UUID id : made.viewers) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.hideBossBar(made.bar);
        }
        made.viewers.clear();
        if (made.label != null) made.label.remove();
        if (made.prizeDisplay != null) made.prizeDisplay.remove();
        if (point == made) point = null;
    }
}
