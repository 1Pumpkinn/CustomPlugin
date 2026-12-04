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
 * Capture the point: circles appear at spots announced in chat, each with its own prize (a tier
 * {@code reward.tier-weapon} weapon, picked when the point appears) floating above it. Several points can be up at
 * once ({@code points-per-event} appear together, {@code /event capture start} adds one more, up to
 * {@code max-active}), each with its own timer, bar and winner.
 *
 * <p>Every second a player is alone in a circle adds one second to their own time; nothing drains or resets. Only
 * players wearing armor count (see {@code min-armor-pieces}): a player with no armor is ignored, neither capturing
 * nor blocking. When two or more armored players are in the same circle it is contested and the capture is paused for
 * everybody until only one of them is left. The first player whose time reaches {@code capture-seconds} wins the prize
 * (into their inventory, then their crafting grid, then the floor). A point appears between
 * {@code min-spawn-distance} and {@code max-spawn-distance} blocks from the world spawn, and at least
 * {@code min-point-distance} blocks from the other points. If nobody captures one within {@code duration-minutes}
 * it ends.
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
    /** How many times a random spot is re-rolled when it is too close to another point. */
    private static final int SPOT_TRIES = 8;

    private final JavaPlugin plugin;
    private final EventLocations locations;
    private final WeaponRewards rewards;
    private final KillToken killToken;

    /** Points that are being placed (a spot is still being looked for). */
    private int starting;
    /** Bumped by {@link #stop()} so a spot that was still being looked for is dropped instead of launched. */
    private int epoch;
    private final List<Point> points = new ArrayList<>();

    /** Everything one running point is made of. */
    private static final class Point {
        private final int number;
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
        /** How the prize is drawn: display context, scale and the model's visual center (see {@link ModelPivot}). */
        private ModelPivot.Fit fit;
        private BukkitTask logic;
        private BukkitTask visuals;
        private BukkitTask timeout;
        /** Seconds each player has spent in the circle. */
        private final Map<UUID, Integer> seconds = new HashMap<>();
        private UUID leader;
        private String leaderName = "";
        private int leaderSeconds;
        /** Exactly one armored player is in the circle and gaining time. */
        private boolean occupied;
        /** Two or more armored players are in the circle: nobody gains time. */
        private boolean contested;
        /** Height of the lowest and the highest ring particle, refreshed every time the ring is drawn. */
        private double bottomY;
        private double topY;
        private final Set<UUID> viewers = new HashSet<>();

        private Point(int number, World world, Location center, double radius, int captureSeconds) {
            this.number = number;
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
        return !points.isEmpty() || starting > 0;
    }

    @Override
    public String status() {
        if (points.isEmpty()) return starting > 0 ? "finding a spot" : "not running";
        List<String> parts = new ArrayList<>();
        for (Point made : points) {
            Location at = made.center;
            parts.add("#" + made.number + " at " + at.getBlockX() + ", " + at.getBlockY() + ", " + at.getBlockZ()
                    + (made.contested ? " (contested)" : "")
                    + (made.leader == null ? ", nobody has any time yet" : ", " + made.leaderName + " leads with "
                    + format(made.leaderSeconds) + " / " + format(made.captureSeconds)));
        }
        return String.join("  |  ", parts);
    }

    @Override
    public void start(Location at, Consumer<String> reply) {
        int max = maxActive();
        int room = max - points.size() - starting;
        if (room <= 0) {
            reply.accept("There are already " + max + " capture points running (" + status() + ").");
            return;
        }
        if (at != null) {
            Point made = launch(at);
            reply.accept("Capture point #" + made.number + " started at " + at.getBlockX() + ", " + at.getBlockZ() + ".");
            return;
        }
        // A random start spawns points-per-event points at once (fewer if that would go over max-active).
        int wanted = Math.min(room, Math.max(1, plugin.getConfig().getInt(PATH + "points-per-event", 1)));
        starting += wanted;
        placeNext(wanted, epoch, new ArrayList<>(), reply);
    }

    @Override
    public void stop() {
        epoch++;
        starting = 0;
        for (Point made : new ArrayList<>(points)) clear(made);
    }

    private int maxActive() {
        return Math.max(1, plugin.getConfig().getInt(PATH + "max-active", 5));
    }

    /** Finds a spot and launches one point, then goes on with the rest. Answers once, when the last one is placed. */
    private void placeNext(int remaining, int myEpoch, List<String> placed, Consumer<String> reply) {
        if (remaining <= 0) {
            reply.accept(placed.size() == 1 ? "Capture point started at " + placed.get(0) + "."
                    : placed.size() + " capture points started at " + String.join("; ", placed) + ".");
            return;
        }
        findSpot(SPOT_TRIES, myEpoch, spot -> {
            if (myEpoch != epoch) return; // stopped while looking: stop() already reset the counter
            starting--;
            if (spot == null || points.size() >= maxActive()) {
                starting -= remaining - 1; // give up on the rest
                if (placed.isEmpty()) {
                    reply.accept(spot == null ? "Could not find a good spot for the capture point, try again."
                            : "There are already " + maxActive() + " capture points running.");
                } else {
                    reply.accept(placed.size() + " capture point(s) started at " + String.join("; ", placed)
                            + ", could not find a spot for the rest.");
                }
                return;
            }
            Point made = launch(spot);
            placed.add("#" + made.number + " " + spot.getBlockX() + ", " + spot.getBlockZ());
            placeNext(remaining - 1, myEpoch, placed, reply);
        });
    }

    /** A random spot that is not too close to a point that is already up, or null after a few tries. */
    private void findSpot(int triesLeft, int myEpoch, Consumer<Location> done) {
        double min = plugin.getConfig().getDouble(PATH + "min-spawn-distance", 80);
        double max = plugin.getConfig().getDouble(PATH + "max-spawn-distance", 250);
        locations.pick(min, max, spot -> {
            if (myEpoch != epoch) {
                done.accept(null);
                return;
            }
            if (spot == null) {
                done.accept(null);
            } else if (farFromOthers(spot)) {
                done.accept(spot);
            } else if (triesLeft > 1) {
                findSpot(triesLeft - 1, myEpoch, done);
            } else {
                done.accept(null);
            }
        });
    }

    private boolean farFromOthers(Location spot) {
        double radius = Math.max(2, plugin.getConfig().getDouble(PATH + "radius", 6));
        double apart = Math.max(plugin.getConfig().getDouble(PATH + "min-point-distance", 60), radius * 2 + 10);
        for (Point other : points) {
            if (!other.world.equals(spot.getWorld())) continue;
            if (other.center.distanceSquared(spot) < apart * apart) return false;
        }
        return true;
    }

    /** The lowest number not used by a point that is up, so the points are #1, #2, #3... */
    private int freeNumber() {
        int number = 1;
        while (true) {
            boolean taken = false;
            for (Point other : points) {
                if (other.number == number) {
                    taken = true;
                    break;
                }
            }
            if (!taken) return number;
            number++;
        }
    }

    // ------------------------------------------------------------------ Running

    private Point launch(Location spot) {
        // No yaw or pitch: a point started with "here" would carry the admin's look direction, and the prize display
        // (which is not a billboard) would be tilted by it, so its spin would wobble instead of turning on its axis.
        Location center = spot.clone();
        center.setYaw(0f);
        center.setPitch(0f);
        World world = center.getWorld();
        double radius = Math.max(2, plugin.getConfig().getDouble(PATH + "radius", 6));
        int seconds = Math.max(5, plugin.getConfig().getInt(PATH + "capture-seconds", 180));
        Point made = new Point(freeNumber(), world, center.clone(), radius, seconds);
        points.add(made);

        made.bar = BossBar.bossBar(Component.text("Capture Point #" + made.number, NamedTextColor.WHITE), 0f,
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
        Component labelText = LegacyComponentSerializer.legacyAmpersand().deserialize("&b&lCapture Point #" + made.number);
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
            made.fit = ModelPivot.fit(plugin, shown.getItemMeta().getItemModel(), PRIZE_SCALE);
            final ModelPivot.Fit fit = made.fit;
            made.prizeDisplay = world.spawn(center.clone().add(0, PRIZE_HEIGHT, 0), ItemDisplay.class, display -> {
                display.setItemStack(shown);
                display.setRotation(0f, 0f);
                display.setItemDisplayTransform(fit.context());
                display.setBillboard(Display.Billboard.FIXED);
                display.setTeleportDuration(0);
                display.setTransformation(prizeTransformation(fit, 0f));
                display.setInterpolationDuration(PRIZE_TURN_TICKS);
                display.setInterpolationDelay(0);
                display.setPersistent(false);
                display.setInvulnerable(true);
                display.setGravity(false);
            });
        }

        announce("Capture point #" + made.number + " has appeared" + where(center));
        for (Player player : world.getPlayers()) player.playSound(player.getLocation(), Sound.EVENT_RAID_HORN, 1f, 1f);

        made.logic = new BukkitRunnable() {
            @Override
            public void run() {
                if (!points.contains(made)) {
                    cancel();
                    return;
                }
                tick(made);
            }
        }.runTaskTimer(plugin, 20L, 20L);

        made.visuals = new BukkitRunnable() {
            @Override
            public void run() {
                if (!points.contains(made)) {
                    cancel();
                    return;
                }
                draw(made);
            }
        }.runTaskTimer(plugin, 0L, 5L);

        long timeoutTicks = (long) (Math.max(1, plugin.getConfig().getDouble(PATH + "duration-minutes", 15)) * 60 * 20);
        made.timeout = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!points.contains(made)) return;
            announce("Nobody captured point #" + made.number + " in time. It is gone.");
            clear(made);
        }, timeoutTicks);
        return made;
    }

    /**
     * Once a second: the players really in the circle are collected, then one armored player alone gets one more
     * second. Two or more armored players pause it (contested). A player with no armor is ignored altogether.
     */
    private void tick(Point made) {
        List<Player> counting = new ArrayList<>();
        int minArmor = Math.max(0, plugin.getConfig().getInt(PATH + "min-armor-pieces", 1));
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
            if (armorPieces(player) < minArmor) {
                // Not wearing armor: does not count and does not stop anybody else.
                player.sendActionBar(Component.text("You need to wear armor to capture", NamedTextColor.RED));
                continue;
            }
            counting.add(player);
        }

        made.contested = counting.size() > 1;
        made.occupied = counting.size() == 1;
        Player winner = null;
        if (made.contested) {
            for (Player player : counting) {
                player.sendActionBar(Component.text("Contested! Capture paused while others are in the circle",
                        NamedTextColor.RED));
            }
        } else if (made.occupied) {
            Player player = counting.get(0);
            int time = made.seconds.merge(player.getUniqueId(), 1, Integer::sum);
            if (time > made.leaderSeconds) {
                made.leader = player.getUniqueId();
                made.leaderName = player.getName();
                made.leaderSeconds = time;
            }
            player.sendActionBar(Component.text("Capture time " + format(time) + " / " + format(made.captureSeconds),
                    NamedTextColor.GREEN));
            if (time >= made.captureSeconds) winner = player;
        }

        updateBar(made);
        if (winner != null) captured(made, winner);
    }

    /** How many of the four armor slots hold a real armor piece (a pumpkin or a skull on the head is not armor). */
    private static int armorPieces(Player player) {
        int pieces = 0;
        for (ItemStack piece : player.getInventory().getArmorContents()) {
            if (piece == null || piece.isEmpty()) continue;
            String name = piece.getType().name();
            if (name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE") || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS")) {
                pieces++;
            }
        }
        return pieces;
    }

    private void updateBar(Point made) {
        String prefix = "Capture Point #" + made.number;
        String name = made.leader == null
                ? prefix
                : prefix + " - " + made.leaderName + " leads " + format(made.leaderSeconds) + " / " + format(made.captureSeconds);
        if (made.contested) name = prefix + " - CONTESTED, paused";
        made.bar.name(Component.text(name, made.contested ? NamedTextColor.RED : NamedTextColor.WHITE));
        made.bar.color(made.contested ? BossBar.Color.RED : made.occupied ? BossBar.Color.GREEN : BossBar.Color.WHITE);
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

    /** The ring on the ground (white when nobody is in it, green when one player is capturing, red when contested) and a beam in the middle. */
    private void draw(Point made) {
        // Spin with interpolation: a new target every draw, the client slides to it. Re-teleporting the display (what
        // this used to do) is what made it jitter.
        if (made.prizeDisplay != null && made.prizeDisplay.isValid()) {
            made.spin += PRIZE_SPIN; // never wrapped: a bigger angle is the same turn and keeps the spin going one way
            made.prizeDisplay.setTransformation(prizeTransformation(made.fit, made.spin));
            made.prizeDisplay.setInterpolationDelay(0);
            made.prizeDisplay.setInterpolationDuration(PRIZE_TURN_TICKS);
        }
        Color color = made.contested ? Color.RED : made.occupied ? Color.LIME : Color.WHITE;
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
     * The prize turned {@code degrees} around the up axis, scaled, and moved so that the model's own center stays on
     * the axis instead of the model swinging around the display's origin like a moon.
     */
    private static Transformation prizeTransformation(ModelPivot.Fit fit, float degrees) {
        AxisAngle4f turn = new AxisAngle4f((float) Math.toRadians(degrees), 0f, 1f, 0f);
        Vector3f offset = new Vector3f(fit.pivot()).mul(fit.scale());
        new Quaternionf(turn).transform(offset);
        offset.negate();
        return new Transformation(offset, turn, new Vector3f(fit.scale(), fit.scale(), fit.scale()), new AxisAngle4f());
    }

    private void captured(Point made, Player winner) {
        announce(winner.getName() + " captured point #" + made.number + "!");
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
        winner.sendMessage(Component.text("You captured point #" + made.number + " and got your reward!", NamedTextColor.GREEN));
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
        if (points.isEmpty() || player.getGameMode() == GameMode.CREATIVE) return false; // admins can still work on it
        for (Point made : points) {
            if (!block.getWorld().equals(made.world)) continue;
            double dx = block.getX() + 0.5 - made.center.getX();
            double dz = block.getZ() + 0.5 - made.center.getZ();
            double reach = made.radius + 0.5; // the blocks the ring is drawn over count too
            if (dx * dx + dz * dz <= reach * reach) return true;
        }
        return false;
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
        points.remove(made);
    }
}
