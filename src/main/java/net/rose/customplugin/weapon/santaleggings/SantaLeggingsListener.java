package net.rose.customplugin.weapon.santaleggings;

import net.rose.customplugin.api.motion.Glide;
import net.rose.customplugin.api.cooldown.CooldownBars;
import net.rose.customplugin.feature.limit.WeaponLimit;
import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Double-tap W, A, S or D to dash that way, leaving smoke.
 *
 * <p>Uses velocity, not teleporting, so the wearer can be hit mid-dash and the combat teleport guard isn't
 * involved. No dash (or cooldown) with less than {@link #MIN_DASH} room, in spawn, mounted or gliding.
 */
public final class SantaLeggingsListener implements Listener {

    private static final String DASH_ID = "santa_dash";
    /** Leggings inventory slot. */
    private static final int LEGGINGS_SLOT = 37;
    /** Double-tap window. */
    private static final long DOUBLE_TAP_MS = 300;
    /** Wall check step. */
    private static final double STEP = 0.25;
    /** Blocks per tick (~6 ticks total). */
    private static final double SPEED = 0.9;
    /** Hard time limit. */
    private static final int MAX_TICKS = 12;
    /** Speed kept at the end. */
    private static final double EXIT_SPEED = 0.25;
    private static final String GLIDE_ID = "santa_leggings";
    /** Minimum room to dash. */
    private static final double MIN_DASH = 1.0;
    /** Allows standing flush on surfaces. */
    private static final double BOX_SHRINK = 0.01;

    private enum Key { FORWARD, BACKWARD, LEFT, RIGHT }

    /** Last input and press times. */
    private static final class Taps {
        boolean[] down = new boolean[Key.values().length];
        long[] pressedAt = new long[Key.values().length];
    }

    private final JavaPlugin plugin;
    private final SantaLeggings leggings;
    private final WeaponLimit limit;
    private final CooldownBars cooldowns;
    private final Map<UUID, Taps> taps = new HashMap<>();
    private final Map<UUID, BukkitTask> dashes = new HashMap<>();

    public SantaLeggingsListener(JavaPlugin plugin, SantaLeggings leggings, WeaponLimit limit, CooldownBars cooldowns) {
        this.plugin = plugin;
        this.leggings = leggings;
        this.limit = limit;
        this.cooldowns = cooldowns;
    }

    /** Clears taps and stops dashes. */
    public void shutdown() {
        taps.clear();
        // Glide.stopAll restores gravity on disable
        dashes.values().forEach(BukkitTask::cancel);
        dashes.clear();
    }

    private void stopDash(Player player) {
        BukkitTask task = dashes.remove(player.getUniqueId());
        if (task != null) task.cancel();
        Glide.stop(plugin, player, GLIDE_ID);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        cooldowns.resume(event.getPlayer()); // resume the cooldown bar after relog
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        taps.remove(event.getPlayer().getUniqueId());
        stopDash(event.getPlayer());
        cooldowns.hideAll(event.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        taps.remove(event.getEntity().getUniqueId());
        stopDash(event.getEntity());
    }

    private boolean active(Player player) {
        return player.isOnline() && !player.isDead() && leggings.isWorn(player)
                && !limit.disabledSlots(player).containsKey(LEGGINGS_SLOT)
                && !AbilityZone.contains(player);
    }

    @EventHandler(ignoreCancelled = true)
    public void onInput(PlayerInputEvent event) {
        Player player = event.getPlayer();
        if (!active(player)) {
            taps.remove(player.getUniqueId());
            return;
        }
        Taps state = taps.computeIfAbsent(player.getUniqueId(), id -> new Taps());
        Input input = event.getInput();
        boolean[] now = {input.isForward(), input.isBackward(), input.isLeft(), input.isRight()};
        long time = System.currentTimeMillis();

        Key dash = null;
        for (Key key : Key.values()) {
            int i = key.ordinal();
            boolean pressed = now[i] && !state.down[i];
            state.down[i] = now[i];
            if (!pressed) continue;
            if (time - state.pressedAt[i] <= DOUBLE_TAP_MS) {
                state.pressedAt[i] = 0;
                if (dash == null) dash = key;
            } else {
                state.pressedAt[i] = time;
            }
        }
        if (dash != null) dash(player, dash, state);
    }

    private void dash(Player player, Key key, Taps state) {
        if (player.isInsideVehicle() || player.isGliding() || player.isSleeping()) return;
        if (cooldowns.isOnCooldown(player, DASH_ID)) return; // boss bar shows time left
        if (dashes.containsKey(player.getUniqueId())) return;

        Vector direction = direction(player, key);
        double distance = clearDistance(player, direction, SantaLeggings.DASH_BLOCKS);
        if (distance < MIN_DASH) return; // blocked: keep the dash

        Location start = player.getLocation();
        smokePuff(start);
        player.getWorld().playSound(start, Sound.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 1.0f, 0.6f);

        cooldowns.start(player, DASH_ID, "Santa Dash", SantaLeggings.COOLDOWN_SECONDS * 1000L);
        java.util.Arrays.fill(state.pressedAt, 0);
        run(player, direction, distance);
    }

    /** Dashes {@code distance} blocks with smoke. */
    private void run(Player player, Vector direction, double distance) {
        UUID id = player.getUniqueId();
        Location origin = player.getLocation();
        // timed, as player positions lag by ping
        int dashTicks = Math.min(MAX_TICKS, (int) Math.ceil(distance / SPEED));
        Vector velocity = direction.clone().multiply(distance / dashTicks);
        int smokeTicks = dashTicks + player.getPing() / 50 + 2; // smoke continues for the lag
        BukkitTask task = new BukkitRunnable() {
            private Location last = origin;
            private int ticks = 0;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || player.isInsideVehicle() || player.isGliding()
                        || !leggings.isWorn(player) || !last.getWorld().equals(player.getWorld())) {
                    stopDash(player);
                    return;
                }
                if (ticks == 0) {
                    Glide.launch(plugin, player, GLIDE_ID, velocity);
                } else {
                    Location now = player.getLocation();
                    smoke(last, now);
                    last = now;
                }
                if (ticks == dashTicks) {
                    Glide.stop(plugin, player, GLIDE_ID);
                    player.setVelocity(velocity.clone().multiply(EXIT_SPEED));
                }
                if (ticks++ >= smokeTicks) stopDash(player);
            }
        }.runTaskTimer(plugin, 0L, 1L);
        dashes.put(id, task);
    }

    /** Horizontal direction of the key relative to facing. */
    private static Vector direction(Player player, Key key) {
        double yaw = Math.toRadians(player.getLocation().getYaw());
        Vector forward = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        Vector right = new Vector(-Math.cos(yaw), 0, -Math.sin(yaw));
        return switch (key) {
            case FORWARD -> forward;
            case BACKWARD -> forward.multiply(-1);
            case RIGHT -> right;
            case LEFT -> right.multiply(-1);
        };
    }

    /** Free distance before hitting a block, up to {@code max}. */
    private double clearDistance(Player player, Vector direction, double max) {
        World world = player.getWorld();
        BoundingBox box = player.getBoundingBox().expand(-BOX_SHRINK);
        double clear = 0;
        for (double d = STEP; d <= max + 1e-6; d += STEP) {
            BoundingBox moved = box.clone().shift(direction.clone().multiply(d));
            double x = moved.getCenterX();
            double z = moved.getCenterZ();
            if (!world.isChunkLoaded((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4)) break;
            if (world.hasCollisionsIn(moved)) break;
            clear = d;
        }
        return clear;
    }

    /** Smoke along the last stretch. */
    private void smoke(Location from, Location to) {
        World world = to.getWorld();
        double length = from.distance(to);
        int points = Math.max(1, (int) Math.ceil(length / 0.5));
        for (int i = 0; i < points; i++) {
            double t = (double) i / points;
            Location at = from.clone().add(to.clone().subtract(from).toVector().multiply(t)).add(0, 0.6, 0);
            world.spawnParticle(Particle.LARGE_SMOKE, at, 3, 0.25, 0.4, 0.25, 0.01);
            world.spawnParticle(Particle.CLOUD, at, 2, 0.3, 0.3, 0.3, 0.02);
        }
    }

    /** Lingering puffs at the start. */
    private void smokePuff(Location start) {
        start.getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, start.clone().add(0, 0.5, 0), 8, 0.4, 0.3, 0.4, 0.02);
    }
}
