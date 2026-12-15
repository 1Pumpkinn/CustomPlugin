package net.rose.customPlugin.weapon.santaleggings;

import net.kyori.adventure.bossbar.BossBar;
import net.rose.customPlugin.api.cooldown.CooldownBars;
import net.rose.customPlugin.limit.WeaponLimit;
import net.rose.customPlugin.spawn.AbilityZone;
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
 * Santa Leggings: while they are worn (and not disabled by the weapon limit), pressing the same movement key (W, A, S
 * or D) twice within {@link #DOUBLE_TAP_MS} dashes the wearer {@link SantaLeggings#DASH_BLOCKS} blocks in that direction
 * (relative to where they are looking, sideways and backwards included), then the leggings are on a
 * {@link SantaLeggings#COOLDOWN_SECONDS} second cooldown. A cloud of smoke is left along the path behind them.
 *
 * <p>The dash is real movement, not a teleport: for a few ticks the wearer's velocity is set to a fast, constant
 * speed in the chosen direction, so they sweep through the air or along the ground, can be hit on the way, and are
 * never moved by a teleport (so the combat teleport guard is not involved at all). It ends when the distance is
 * covered, when a wall stops them, or when the wearer dies, quits, mounts or glides. The wearer's velocity is
 * never cleared at the end, so the last push fades out through normal friction.
 *
 * <p>The dash does nothing (and costs no cooldown) if there is less than {@link #MIN_DASH} blocks of room. Nothing
 * happens in the spawn zone (see {@link AbilityZone}), on a mount, or while gliding.
 *
 * <p>A key press is read from {@link PlayerInputEvent}, which only fires when the keys change, so a press is the
 * moment a key goes from up to down. Per-player state is a few numbers, dropped on quit and death.
 */
public final class SantaLeggingsListener implements Listener {

    private static final String DASH_ID = "santa_dash";
    /** The leggings are slot 37 in a player's inventory. */
    private static final int LEGGINGS_SLOT = 37;
    /** The second press has to come within this long after the first. */
    private static final long DOUBLE_TAP_MS = 300;
    /** The dash is checked for walls in steps this long (in blocks). */
    private static final double STEP = 0.25;
    /** How far the wearer is pushed each tick of the dash (in blocks), so the whole dash takes about 6 ticks. */
    private static final double SPEED = 0.9;
    /** A dash never runs longer than this many ticks, whatever happens. */
    private static final int MAX_TICKS = 12;
    /** Moving less than this fraction of the push in one tick means something is in the way, and the dash ends. */
    private static final double STUCK_RATIO = 0.25;
    /** Less room than this (in blocks) and the dash does not happen at all. */
    private static final double MIN_DASH = 1.0;
    /** A box a hair smaller than the player, so standing flush against the ground or a wall is not a collision. */
    private static final double BOX_SHRINK = 0.01;

    private enum Key { FORWARD, BACKWARD, LEFT, RIGHT }

    /** The last input of one player and when each key was last pressed. */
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

    /** Forgets every player's taps and stops every dash that is still running. */
    public void shutdown() {
        taps.clear();
        dashes.values().forEach(BukkitTask::cancel);
        dashes.clear();
    }

    private void stopDash(UUID id) {
        BukkitTask task = dashes.remove(id);
        if (task != null) task.cancel();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        cooldowns.resume(event.getPlayer()); // the cooldown survives a relog, its bar comes back with it
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        taps.remove(event.getPlayer().getUniqueId());
        stopDash(event.getPlayer().getUniqueId());
        cooldowns.hideAll(event.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        taps.remove(event.getEntity().getUniqueId());
        stopDash(event.getEntity().getUniqueId());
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
        if (cooldowns.isOnCooldown(player, DASH_ID)) return; // still on cooldown: the boss bar shows the time left
        if (dashes.containsKey(player.getUniqueId())) return;

        Vector direction = direction(player, key);
        if (clearDistance(player, direction, SantaLeggings.DASH_BLOCKS) < MIN_DASH) return; // a wall in the way: keep the dash for later

        Location start = player.getLocation();
        smokePuff(start);
        player.getWorld().playSound(start, Sound.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 1.0f, 0.6f);

        cooldowns.start(player, DASH_ID, "Santa Dash", BossBar.Color.RED, SantaLeggings.COOLDOWN_SECONDS * 1000L);
        java.util.Arrays.fill(state.pressedAt, 0);
        run(player, direction);
    }

    /** Pushes the player along {@code direction} every tick until the dash length is covered or something stops it. */
    private void run(Player player, Vector direction) {
        UUID id = player.getUniqueId();
        Location origin = player.getLocation();
        BukkitTask task = new BukkitRunnable() {
            private Location last = origin;
            private double travelled = 0;
            private double expected = 0;
            private int ticks = 0;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || player.isInsideVehicle() || player.isGliding()
                        || !leggings.isWorn(player) || !last.getWorld().equals(player.getWorld())) {
                    finish();
                    return;
                }
                Location now = player.getLocation();
                if (ticks > 0) {
                    double moved = Math.hypot(now.getX() - last.getX(), now.getZ() - last.getZ());
                    travelled += moved;
                    smoke(last, now);
                    if (moved < expected * STUCK_RATIO) { // pushed into something and went nowhere
                        finish();
                        return;
                    }
                }
                double remaining = SantaLeggings.DASH_BLOCKS - travelled;
                if (remaining <= 0.05 || ++ticks > MAX_TICKS) {
                    finish();
                    return;
                }
                double step = Math.min(SPEED, remaining);
                double room = clearDistance(player, direction, step);
                if (room < step) step = room;
                if (step <= 0.05) {
                    finish();
                    return;
                }
                expected = step;
                last = now;
                double y = player.isOnGround() ? 0 : player.getVelocity().getY();
                player.setVelocity(direction.clone().multiply(step).setY(y));
            }

            private void finish() {
                stopDash(id);
            }
        }.runTaskTimer(plugin, 0L, 1L);
        dashes.put(id, task);
    }

    /** The way the key points: forward is where the player faces on the ground (up and down is ignored). */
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

    /** How far the player can move along {@code direction} (at most {@code max} blocks) before they would hit a block. */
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

    /** A cloud of smoke along the stretch the player just covered. */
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

    /** A few slow, rising puffs that hang around where the dash began. */
    private void smokePuff(Location start) {
        start.getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, start.clone().add(0, 0.5, 0), 8, 0.4, 0.3, 0.4, 0.02);
    }
}
