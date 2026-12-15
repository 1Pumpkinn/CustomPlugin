package net.rose.customPlugin.weapon.santaleggings;

import net.kyori.adventure.bossbar.BossBar;
import net.rose.customPlugin.api.cooldown.CooldownBars;
import net.rose.customPlugin.combat.CombatTeleportGuard;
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
 * <p>The dash stops short of a wall instead of going through it, and it does nothing (and costs no cooldown) if there
 * is less than {@link #MIN_DASH} blocks of room. Nothing happens in the spawn zone (see {@link AbilityZone}), on a
 * mount, or while gliding. The dash is the leggings' own ability, so the combat teleport guard lets it through.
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

    public SantaLeggingsListener(JavaPlugin plugin, SantaLeggings leggings, WeaponLimit limit, CooldownBars cooldowns) {
        this.plugin = plugin;
        this.leggings = leggings;
        this.limit = limit;
        this.cooldowns = cooldowns;
    }

    /** Forgets every player's taps. The dash itself is instant, so nothing else is running. */
    public void shutdown() {
        taps.clear();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        cooldowns.resume(event.getPlayer()); // the cooldown survives a relog, its bar comes back with it
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        taps.remove(event.getPlayer().getUniqueId());
        cooldowns.hideAll(event.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        taps.remove(event.getEntity().getUniqueId());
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

        Vector direction = direction(player, key);
        Location start = player.getLocation();
        double distance = clearDistance(player, direction);
        if (distance < MIN_DASH) return; // a wall in the way: keep the dash for later

        Location end = start.clone().add(direction.clone().multiply(distance));
        CombatTeleportGuard.allow(() -> player.teleport(end));
        smoke(start, end, direction);
        player.getWorld().playSound(start, Sound.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 1.0f, 0.6f);

        cooldowns.start(player, DASH_ID, "Santa Dash", BossBar.Color.RED, SantaLeggings.COOLDOWN_SECONDS * 1000L);
        java.util.Arrays.fill(state.pressedAt, 0);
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

    /** How far the player can move along {@code direction} (at most the dash length) before they would hit a block. */
    private double clearDistance(Player player, Vector direction) {
        World world = player.getWorld();
        BoundingBox box = player.getBoundingBox().expand(-BOX_SHRINK);
        double clear = 0;
        for (double d = STEP; d <= SantaLeggings.DASH_BLOCKS + 1e-6; d += STEP) {
            BoundingBox moved = box.clone().shift(direction.clone().multiply(d));
            double x = moved.getCenterX();
            double z = moved.getCenterZ();
            if (!world.isChunkLoaded((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4)) break;
            if (world.hasCollisionsIn(moved)) break;
            clear = d;
        }
        return clear;
    }

    /** A cloud of smoke along the path the player just took, thickest where they started. */
    private void smoke(Location start, Location end, Vector direction) {
        World world = start.getWorld();
        double length = start.distance(end);
        int points = (int) Math.ceil(length / 0.5);
        for (int i = 0; i <= points; i++) {
            double t = points == 0 ? 0 : (double) i / points;
            Location at = start.clone().add(direction.clone().multiply(length * t)).add(0, 0.6, 0);
            world.spawnParticle(Particle.LARGE_SMOKE, at, 3, 0.25, 0.4, 0.25, 0.01);
            world.spawnParticle(Particle.CLOUD, at, 2, 0.3, 0.3, 0.3, 0.02);
        }
        // A few slow, rising puffs that hang around where the dash began.
        world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, start.clone().add(0, 0.5, 0), 8, 0.4, 0.3, 0.4, 0.02);
    }
}
