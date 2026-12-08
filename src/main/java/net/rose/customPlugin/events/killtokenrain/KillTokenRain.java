package net.rose.customPlugin.events.killtokenrain;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.events.EventLocations;
import net.rose.customPlugin.events.ServerEvent;
import net.rose.customPlugin.spawn.SpawnZone;
import net.rose.customPlugin.weapon.killtoken.KillToken;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * Kill Token Rain: for {@code duration-minutes} (5) every player kill drops {@code kill-tokens} (2) kill tokens
 * instead of one, and kill tokens fall from the sky around every player. A victim wearing no armor still drops
 * nothing (see {@link net.rose.customPlugin.weapon.killtoken.KillTokenListener}).
 *
 * <p>It looks like rain: every {@code drop-every-ticks} (10 ticks) {@code tokens-per-drop} (1) token falls at a
 * random spot within {@code radius} (100) blocks of the middle of the spawn zone (the WorldGuard region, not the
 * world spawn; the world spawn is used only if there is no spawn zone in the world), from {@code height} blocks up. It
 * rains around the zone, not on players, and never inside it or within {@code region-margin} blocks of it, so
 * nobody can sit in spawn and collect tokens. A token that is not picked up vanishes after
 * {@code token-lifetime-seconds} (60) so the rain does not pile up. Spots in chunks that are not loaded are skipped.
 *
 * <p>Everything is read from {@code events.kill-token-rain} in config.yml. Nothing is saved: a restart ends the rain.
 */
public final class KillTokenRain implements ServerEvent, Listener {

    private static final String PATH = "events.kill-token-rain.";
    private static final int ITEM_DESPAWN_TICKS = 6000; // vanilla: a dropped item vanishes after 5 minutes

    private final JavaPlugin plugin;
    private final KillToken killToken;
    private final SpawnZone spawnZone;
    private final EventLocations locations;

    private BukkitTask task;
    private BossBar bar;
    private int totalSeconds;
    private int secondsLeft;

    // Read once when the rain starts, because it drops something every few ticks.
    private int perDrop;
    private double radius;
    private double height;
    private double margin;
    private int lifetimeTicks;

    public KillTokenRain(JavaPlugin plugin, KillToken killToken, SpawnZone spawnZone, EventLocations locations) {
        this.plugin = plugin;
        this.killToken = killToken;
        this.spawnZone = spawnZone;
        this.locations = locations;
    }

    @Override
    public String id() {
        return "killtokenrain";
    }

    @Override
    public String displayName() {
        return "Kill Token Rain";
    }

    @Override
    public String configKey() {
        return "kill-token-rain";
    }

    @Override
    public boolean isActive() {
        return task != null;
    }

    @Override
    public String status() {
        return isActive() ? "raining, " + format(secondsLeft) + " left" : "not running";
    }

    /** How many tokens a player kill drops right now: the configured amount during the rain, otherwise 1. */
    public int tokensPerKill() {
        return isActive() ? Math.max(1, plugin.getConfig().getInt(PATH + "kill-tokens", 2)) : 1;
    }

    @Override
    public void start(Location at, Consumer<String> reply) {
        if (isActive()) {
            reply.accept("The Kill Token Rain is already running.");
            return;
        }

        totalSeconds = Math.max(1, (int) Math.round(plugin.getConfig().getDouble(PATH + "duration-minutes", 5) * 60));
        secondsLeft = totalSeconds;

        bar = BossBar.bossBar(barName(), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.showBossBar(bar);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 0.8f);
        }

        int dropEveryTicks = Math.max(1, plugin.getConfig().getInt(PATH + "drop-every-ticks", 10));
        perDrop = Math.max(1, plugin.getConfig().getInt(PATH + "tokens-per-drop", 1));
        radius = Math.max(5, plugin.getConfig().getDouble(PATH + "radius", 100));
        height = Math.max(3, plugin.getConfig().getDouble(PATH + "height", 25));
        margin = Math.max(0, plugin.getConfig().getDouble(PATH + "region-margin", 3));
        lifetimeTicks = Math.max(20, plugin.getConfig().getInt(PATH + "token-lifetime-seconds", 60) * 20);

        task = new BukkitRunnable() {
            private int ticks = 0;

            @Override
            public void run() {
                ticks++;
                if (ticks % dropEveryTicks == 0) rain();

                if (ticks % 20 != 0) return;
                secondsLeft = Math.max(0, totalSeconds - ticks / 20);
                updateBar();
                if (secondsLeft <= 0) {
                    plugin.getServer().broadcast(Component.text("The Kill Token Rain has ended.", NamedTextColor.RED));
                    stop();
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);

        plugin.getServer().broadcast(Component.text("Kill Token Rain! For the next " + describe(totalSeconds)
                + " every kill gives " + tokensPerKill() + " Kill Tokens and Kill Tokens rain from the sky around spawn!", NamedTextColor.RED));
        reply.accept("Kill Token Rain started for " + describe(totalSeconds) + ".");
    }

    @Override
    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (bar != null) {
            for (Player player : Bukkit.getOnlinePlayers()) player.hideBossBar(bar);
            bar = null;
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (bar != null) event.getPlayer().showBossBar(bar);
    }

    // ------------------------------------------------------------------ Rain

    private void rain() {
        World world = locations.world();
        if (world == null) return;
        Location center = spawnZone == null ? null : spawnZone.center(world);
        if (center == null) center = world.getSpawnLocation(); // no spawn zone in this world

        for (int i = 0; i < perDrop; i++) {
            Location spot = spotAround(center);
            if (spot == null) continue;

            spot.getWorld().dropItem(spot, killToken.create(), item -> {
                item.setVelocity(new Vector(0, -0.05, 0));
                item.setTicksLived(Math.max(1, ITEM_DESPAWN_TICKS - lifetimeTicks)); // vanishes after lifetimeTicks
            });
        }
    }

    /**
     * A random spot for a token to start falling from: within the radius of the center, high above the ground, and
     * with the ground under it outside the spawn zone (and its margin). Null if no such spot was found or its chunk
     * is not loaded.
     */
    private Location spotAround(Location center) {
        World world = center.getWorld();

        for (int attempt = 0; attempt < 8; attempt++) {
            double angle = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
            double distance = Math.sqrt(ThreadLocalRandom.current().nextDouble()) * radius;
            int x = center.getBlockX() + (int) Math.round(Math.cos(angle) * distance);
            int z = center.getBlockZ() + (int) Math.round(Math.sin(angle) * distance);
            if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;

            int top = world.getHighestBlockYAt(x, z);
            Location ground = new Location(world, x + 0.5, top, z + 0.5);
            Location sky = new Location(world, x + 0.5, Math.min(world.getMaxHeight() - 1, top + 1 + height), z + 0.5);
            if (spawnZone != null && (spawnZone.isNear(ground, margin) || spawnZone.isNear(sky, margin))) continue;

            return sky;
        }
        return null;
    }

    // ------------------------------------------------------------------ Bar

    private void updateBar() {
        if (bar == null) return;
        bar.name(barName());
        bar.progress(Math.max(0f, Math.min(1f, (float) secondsLeft / Math.max(1, totalSeconds))));
    }

    private Component barName() {
        return Component.text("Kill Token Rain - " + format(secondsLeft) + " left - kills give "
                + Math.max(1, plugin.getConfig().getInt(PATH + "kill-tokens", 2)) + " tokens", NamedTextColor.WHITE);
    }

    /** "5 minutes", "1 minute", "90 seconds". */
    private static String describe(int seconds) {
        if (seconds % 60 == 0) {
            int minutes = seconds / 60;
            return minutes + (minutes == 1 ? " minute" : " minutes");
        }
        return seconds + " seconds";
    }

    private static String format(int seconds) {
        return (seconds / 60) + ":" + String.format("%02d", seconds % 60);
    }
}
