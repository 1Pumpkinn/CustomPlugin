package net.rose.customPlugin.events.killtokenrain;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.events.ServerEvent;
import net.rose.customPlugin.spawn.SpawnZone;
import net.rose.customPlugin.weapon.killtoken.KillToken;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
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
 * <p>Every {@code drop-every-seconds} each player gets {@code tokens-per-drop} tokens falling at a random spot within
 * {@code radius} blocks of them, from {@code height} blocks above the ground. Players standing under a roof or
 * underground get them falling right next to them instead, so they can still be picked up. Spectators and players in
 * the spawn zone get no rain.
 *
 * <p>Everything is read from {@code events.kill-token-rain} in config.yml. Nothing is saved: a restart ends the rain.
 */
public final class KillTokenRain implements ServerEvent, Listener {

    private static final String PATH = "events.kill-token-rain.";

    private final JavaPlugin plugin;
    private final KillToken killToken;
    private final SpawnZone spawnZone;

    private BukkitTask task;
    private BossBar bar;
    private int totalSeconds;
    private int secondsLeft;

    public KillTokenRain(JavaPlugin plugin, KillToken killToken, SpawnZone spawnZone) {
        this.plugin = plugin;
        this.killToken = killToken;
        this.spawnZone = spawnZone;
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

        task = new BukkitRunnable() {
            private int elapsed = 0;

            @Override
            public void run() {
                elapsed++;
                secondsLeft = Math.max(0, totalSeconds - elapsed);
                updateBar();

                int every = Math.max(1, plugin.getConfig().getInt(PATH + "drop-every-seconds", 3));
                if (elapsed % every == 0) rain();

                if (secondsLeft <= 0) {
                    plugin.getServer().broadcast(Component.text("The Kill Token Rain has ended.", NamedTextColor.RED));
                    stop();
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);

        plugin.getServer().broadcast(Component.text("Kill Token Rain! For the next " + describe(totalSeconds)
                + " every kill gives " + tokensPerKill() + " Kill Tokens and Kill Tokens fall from the sky!", NamedTextColor.RED));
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
        int perDrop = Math.max(1, plugin.getConfig().getInt(PATH + "tokens-per-drop", 1));
        double radius = Math.max(1, plugin.getConfig().getDouble(PATH + "radius", 12));
        double height = Math.max(3, plugin.getConfig().getDouble(PATH + "height", 25));

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getGameMode() == GameMode.SPECTATOR || player.isDead()) continue;
            if (spawnZone != null && spawnZone.contains(player.getLocation())) continue;

            for (int i = 0; i < perDrop; i++) {
                Location spot = spotAround(player, radius, height);
                if (spot == null) continue;
                if (spawnZone != null && spawnZone.contains(spot)) continue;

                spot.getWorld().dropItem(spot, killToken.create(), item -> item.setVelocity(new Vector(0, -0.05, 0)));
            }
        }
    }

    /**
     * A random spot for a token to start falling from: high above the ground near the player when they are in the
     * open, or right next to them when they are under a roof or underground. Null if the spot is not loaded.
     */
    private Location spotAround(Player player, double radius, double height) {
        World world = player.getWorld();
        Location at = player.getLocation();

        double angle = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
        double distance = Math.sqrt(ThreadLocalRandom.current().nextDouble()) * radius;
        int x = at.getBlockX() + (int) Math.round(Math.cos(angle) * distance);
        int z = at.getBlockZ() + (int) Math.round(Math.sin(angle) * distance);
        if (!world.isChunkLoaded(x >> 4, z >> 4)) return null;

        int top = world.getHighestBlockYAt(x, z);
        boolean open = world.getEnvironment() == World.Environment.NORMAL && top <= at.getBlockY() + 2;

        if (open) {
            double y = Math.min(world.getMaxHeight() - 1, Math.max(top + 1, at.getY()) + height);
            return new Location(world, x + 0.5, y, z + 0.5);
        }

        Location near = new Location(world, x + 0.5, at.getY() + 3, z + 0.5);
        return near.getBlock().isPassable() ? near : player.getEyeLocation();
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
