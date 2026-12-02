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
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Capture the point: a circle appears at a spot announced in chat. Stand in it to capture it. While exactly one player
 * is inside, their capture bar fills (one second of the bar per second); if two or more are inside it is contested and
 * nothing moves; if nobody is inside, or another player has taken over, the bar drains. When the bar is full its
 * holder wins the reward ({@code reward.kill-tokens} and a random {@code reward.tier-weapon} weapon). If nobody
 * captures it within {@code duration-minutes} the event ends.
 *
 * <p>Everything is read from {@code events.capture-point} in config.yml. Nothing is saved: a restart removes the point.
 */
public final class CapturePoint implements ServerEvent {

    private static final String PATH = "events.capture-point.";
    private static final double VERTICAL_RANGE = 5.0;
    /** Standing more than this far below the point's ground (in a hole you dug) doesn't count. */
    private static final double MAX_BELOW = 1.5;
    private static final double BAR_RANGE = 64.0; // players this close see the capture bar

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
        private BukkitTask logic;
        private BukkitTask visuals;
        private BukkitTask timeout;
        private UUID holder;
        private String holderName = "";
        private int progress;
        private boolean contested;
        private final Set<UUID> viewers = new HashSet<>();

        private Point(World world, Location center, double radius, int captureSeconds) {
            this.world = world;
            this.center = center;
            this.radius = radius;
            this.captureSeconds = captureSeconds;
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
                + (point.holder == null ? ", nobody is capturing" : ", " + point.holderName + " at "
                + (point.progress * 100 / point.captureSeconds) + "%");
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
        locations.pick(spot -> {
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
        int seconds = Math.max(5, plugin.getConfig().getInt(PATH + "capture-seconds", 60));
        Point made = new Point(world, center.clone(), radius, seconds);
        this.point = made;

        made.bar = BossBar.bossBar(Component.text("Capture Point", NamedTextColor.WHITE), 0f,
                BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);
        made.label = world.spawn(center.clone().add(0, 3, 0), TextDisplay.class, text -> {
            text.text(LegacyComponentSerializer.legacyAmpersand().deserialize("&b&lCapture Point"));
            text.setBillboard(Display.Billboard.CENTER);
            text.setSeeThrough(false);
            text.setPersistent(false);
            text.setInvulnerable(true);
            text.setGravity(false);
        });

        announce("A capture point has appeared" + where(center) + "! Stand in the circle alone to capture it.");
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

    /** Once a second: who is on the point, how the bar moves, who sees it, and whether it was captured. */
    private void tick(Point made) {
        List<Player> inside = new ArrayList<>();
        for (Player player : made.world.getPlayers()) {
            GameMode mode = player.getGameMode();
            if (player.isDead() || mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR) continue;
            if (!isInside(made, player.getLocation())) continue;
            if (isHidden(made, player.getLocation())) {
                // They can dig, they just don't count: no progress and they don't contest either.
                player.sendActionBar(Component.text("You can't capture from underground, get back on the surface",
                        NamedTextColor.RED));
                continue;
            }
            inside.add(player);
        }

        made.contested = inside.size() > 1;
        if (inside.size() == 1) {
            Player capturer = inside.get(0);
            if (made.holder == null || made.holder.equals(capturer.getUniqueId())) {
                if (made.holder == null) announce(capturer.getName() + " is capturing the point!");
                made.holder = capturer.getUniqueId();
                made.holderName = capturer.getName();
                made.progress++;
            } else {
                made.progress--; // someone else's progress drains while a new player stands on it
                if (made.progress <= 0) {
                    made.progress = 0;
                    made.holder = capturer.getUniqueId();
                    made.holderName = capturer.getName();
                    announce(capturer.getName() + " is capturing the point!");
                }
            }
        } else if (inside.isEmpty() && made.progress > 0) {
            made.progress--;
            if (made.progress == 0) {
                made.holder = null;
                made.holderName = "";
            }
        }

        updateBar(made);
        if (made.holder != null && made.progress >= made.captureSeconds) captured(made);
    }

    private void updateBar(Point made) {
        String name;
        BossBar.Color color;
        if (made.contested) {
            name = "Contested!";
            color = BossBar.Color.YELLOW;
        } else if (made.holder != null) {
            name = made.holderName + " is capturing";
            color = BossBar.Color.GREEN;
        } else {
            name = "Capture Point";
            color = BossBar.Color.WHITE;
        }
        made.bar.name(Component.text(name + " - " + (made.progress * 100 / made.captureSeconds) + "%", NamedTextColor.WHITE));
        made.bar.color(color);
        made.bar.progress(Math.max(0f, Math.min(1f, (float) made.progress / made.captureSeconds)));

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

    private static boolean isInside(Point made, Location at) {
        double dx = at.getX() - made.center.getX();
        double dz = at.getZ() - made.center.getZ();
        return dx * dx + dz * dz <= made.radius * made.radius && Math.abs(at.getY() - made.center.getY()) <= VERTICAL_RANGE;
    }

    /**
     * Below the point's ground (dug down into a hole) or with blocks overhead (tunnelled under it): such a player
     * is hiding, not capturing.
     */
    private static boolean isHidden(Point made, Location at) {
        if (at.getY() < made.center.getY() - MAX_BELOW) return true;
        int highest = made.world.getHighestBlockYAt(at.getBlockX(), at.getBlockZ(), HeightMap.MOTION_BLOCKING_NO_LEAVES);
        return highest > at.getBlockY() + 1; // something solid sits above their head
    }

    /** The ring on the ground (white when free, green while captured, yellow when contested) and a beam in the middle. */
    private void draw(Point made) {
        Color color = made.contested ? Color.YELLOW : made.holder != null ? Color.LIME : Color.WHITE;
        Particle.DustOptions dust = new Particle.DustOptions(color, 1.6f);
        int points = (int) Math.max(24, made.radius * 6);
        for (int i = 0; i < points; i++) {
            double angle = 2 * Math.PI * i / points;
            double x = made.center.getX() + Math.cos(angle) * made.radius;
            double z = made.center.getZ() + Math.sin(angle) * made.radius;
            made.world.spawnParticle(Particle.DUST, x, made.center.getY() + 0.3, z, 1, 0, 0, 0, 0, dust, true);
        }
        for (double dy = 0; dy < 30; dy += 2) {
            made.world.spawnParticle(Particle.DUST, made.center.getX(), made.center.getY() + dy, made.center.getZ(),
                    1, 0.05, 0, 0.05, 0, dust, true);
        }
    }

    private void captured(Point made) {
        Player winner = Bukkit.getPlayer(made.holder);
        announce((winner != null ? winner.getName() : made.holderName) + " captured the point!");
        made.world.playSound(made.center, Sound.UI_TOAST_CHALLENGE_COMPLETE, 2f, 1f);

        if (winner != null && winner.isOnline()) {
            List<ItemStack> prize = new ArrayList<>();
            int tokens = Math.max(0, plugin.getConfig().getInt(PATH + "reward.kill-tokens", 8));
            while (tokens > 0) {
                int stack = Math.min(tokens, 64);
                prize.add(killToken.create(stack));
                tokens -= stack;
            }
            int tier = plugin.getConfig().getInt(PATH + "reward.tier-weapon", 2);
            if (tier > 0) {
                ItemStack weapon = rewards.randomWeapon(tier, winner);
                if (weapon != null) prize.add(weapon);
            }
            WeaponRewards.give(winner, prize);
            winner.sendMessage(Component.text("You captured the point and got your reward!", NamedTextColor.GREEN));
        }
        clear(made);
    }

    // ------------------------------------------------------------------ Misc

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
        if (point == made) point = null;
    }
}
