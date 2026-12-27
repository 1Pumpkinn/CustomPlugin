package net.rose.customplugin.feature.spawn;

import net.rose.customplugin.feature.combat.CombatListener;
import net.rose.customplugin.feature.combat.CombatTeleportGuard;
import io.papermc.paper.entity.TeleportFlag;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WindCharge;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The "no combat entry" flag on the spawn zone ({@link SpawnZone}). A player in combat can't get into it, however
 * they try:
 * <ul>
 *   <li>walking, sprinting, falling, elytra, riptide, wind charges, mace launches, knockback and chain pulls
 *       (every movement that carries them across the border is undone);</li>
 *   <li>teleports: ender pearls, chorus fruit, portals, commands and other plugins;</li>
 *   <li>boats, minecarts, horses and every other mount (the mount is put back where it last was outside, and a
 *       rider dropped inside by dismounting is sent back too);</li>
 * </ul>
 * While in combat, the border is also drawn as a wall of blocks (client side only, so nothing real is placed and a
 * wind charge can't be used off it) and the player is pushed back a little when they hit it.
 * Fast moves are checked along their whole path, so nothing can jump over the border between two ticks.
 * Players already inside the zone when combat starts can leave freely. Players with
 * {@link CombatListener#BYPASS_PERMISSION} are never in combat, so they are never blocked.
 */
public final class SpawnZoneListener implements Listener {

    private static final long MESSAGE_INTERVAL_MS = 1500;

    private final JavaPlugin plugin;
    private final SpawnZone zone;
    private final CombatListener combat;
    private final BukkitTask mountTask;
    private final BukkitTask wallTask;
    /** Player -> the wall blocks currently shown to them. */
    private final Map<UUID, Set<Location>> shownWalls = new HashMap<>();
    /** What the walls a player sees were last built for, so they are only worked out again when that changes. */
    private final Map<UUID, WallBuild> wallBuild = new HashMap<>();
    private int wallTicks;
    /** Rider -> where their mount last was outside the zone. */
    private final Map<UUID, Location> lastOutside = new HashMap<>();
    private final Map<UUID, Long> lastMessage = new HashMap<>();

    /** The block a player stood on and whether they were in combat when their wall was last built. */
    private record WallBuild(int x, int y, int z, boolean inCombat) {
    }

    public SpawnZoneListener(JavaPlugin plugin, SpawnZone zone, CombatListener combat) {
        this.plugin = plugin;
        this.zone = zone;
        this.combat = combat;
        this.mountTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::checkMounts, 1L, 1L);
        this.wallTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::updateWalls, 1L, 1L);
    }

    public void shutdown() {
        mountTask.cancel();
        wallTask.cancel();
        for (Player player : plugin.getServer().getOnlinePlayers()) clearWall(player);
        shownWalls.clear();
        wallBuild.clear();
        lastOutside.clear();
        lastMessage.clear();
    }

    private boolean active() {
        return zone.isDefined() && plugin.getConfig().getBoolean("combat.spawn-zone.enabled", true);
    }

    private boolean blocked(Player player) {
        return combat.isInCombat(player);
    }

    private void warn(Player player) {
        long now = System.currentTimeMillis();
        Long last = lastMessage.get(player.getUniqueId());
        if (last != null && now - last < MESSAGE_INTERVAL_MS) return;
        lastMessage.put(player.getUniqueId(), now);

        String text = plugin.getConfig().getString("combat.spawn-zone.message", "You can't enter spawn while in combat.");
        player.sendActionBar(Component.text(text, NamedTextColor.RED));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedPosition() || !active()) return;

        Location from = event.getFrom();
        Location to = event.getTo();
        if (!zone.entersBetween(from, to)) return;

        Player player = event.getPlayer();
        if (!blocked(player)) return;

        // Put them back where they were, keeping where they look, and bounce them off the border.
        Location back = from.clone();
        back.setYaw(to.getYaw());
        back.setPitch(to.getPitch());
        event.setTo(back);

        Vector velocity = player.getVelocity();
        Vector away = new Vector(from.getX() - to.getX(), 0, from.getZ() - to.getZ());
        if (away.lengthSquared() > 1.0E-6) {
            double push = plugin.getConfig().getDouble("combat.spawn-zone.push-strength", 0.4);
            away.normalize().multiply(push);
            player.setVelocity(new Vector(away.getX(), Math.min(velocity.getY(), 0.1), away.getZ()));
        } else {
            player.setVelocity(new Vector(0, velocity.getY(), 0));
        }
        warn(player);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (!active()) return;

        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || !zone.contains(to) || zone.contains(from)) return;

        Player player = event.getPlayer();
        if (!blocked(player)) return;

        event.setCancelled(true);
        warn(player);
    }

    /**
     * Riders get no move event, so every tick the mounts of players in combat are checked: a mount that has crossed
     * into the zone is put back where it last was outside (with its riders).
     */
    private void checkMounts() {
        boolean active = active();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            Entity mount = player.getVehicle();
            if (mount == null) {
                lastOutside.remove(id);
                continue;
            }
            // The mount at the bottom of the stack is the one that moves.
            while (mount.getVehicle() != null) mount = mount.getVehicle();

            Location here = mount.getLocation();
            Location safe = lastOutside.get(id);
            boolean sameWorld = safe != null && safe.getWorld() != null && safe.getWorld().equals(here.getWorld());
            boolean entered = active && sameWorld && blocked(player) && zone.entersBetween(safe, here);

            if (!entered) {
                if (!active || !zone.contains(here) || !sameWorld) lastOutside.put(id, here);
                continue;
            }

            Entity moving = mount; // (mount is reassigned above, so a lambda can't capture it)
            moving.setVelocity(new Vector(0, 0, 0));
            CombatTeleportGuard.allow(() -> moving.teleport(safe, PlayerTeleportEvent.TeleportCause.PLUGIN,
                    TeleportFlag.EntityState.RETAIN_PASSENGERS));
            warn(player);
        }
    }

    /**
     * Getting off a boat right at the border can drop the rider inside. The check runs the tick after, once they
     * have been placed, and sends them back to where their mount last was outside.
     */
    @EventHandler(ignoreCancelled = true)
    public void onDismount(EntityDismountEvent event) {
        if (!(event.getEntity() instanceof Player player) || !active()) return;

        Location outside = lastOutside.get(player.getUniqueId());
        if (outside == null) return;
        Location safe = outside.clone();

        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || !blocked(player)) return;
            if (zone.contains(player.getLocation()) && !zone.contains(safe)) {
                CombatTeleportGuard.allow(() -> player.teleport(safe, PlayerTeleportEvent.TeleportCause.PLUGIN));
                warn(player);
            }
        });
    }

    /**
     * Getting on a boat (or any mount) that is already inside the zone carries the player in with it, and no move
     * check ever sees it. A player in combat can't mount anything inside the zone from outside.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMount(EntityMountEvent event) {
        if (!(event.getEntity() instanceof Player player) || !active() || !blocked(player)) return;
        if (!zone.contains(event.getMount().getLocation()) || zone.contains(player.getLocation())) return;

        event.setCancelled(true);
        warn(player);
    }

    /**
     * Clicking the fake wall (or a wind charge going off at it) makes the server send the real block, which is air,
     * and the wall vanishes for that player. It is sent again right after. The wall only draws the border: the
     * checks above are what actually keep players out, wall or no wall.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent event) {
        refreshWall(event.getPlayer());
    }

    /**
     * The wall is only drawn client side, so the server sees air there and would let a player place blocks into it
     * or against it. Nothing can be built on the wall a player is being shown.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlaceOnWall(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        if (!isWallBlock(player, event.getBlockPlaced()) && !isWallBlock(player, event.getBlockAgainst())) return;

        event.setCancelled(true);
        refreshWall(player);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketOnWall(PlayerBucketEmptyEvent event) {
        Player player = event.getPlayer();
        if (!isWallBlock(player, event.getBlock()) && !isWallBlock(player, event.getBlockClicked())) return;

        event.setCancelled(true);
        refreshWall(player);
    }

    private boolean isWallBlock(Player player, Block block) {
        Set<Location> wall = shownWalls.get(player.getUniqueId());
        return wall != null && block != null && wall.contains(block.getLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWindChargeHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof WindCharge)) return;

        Location at = event.getEntity().getLocation();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (!shownWalls.containsKey(player.getUniqueId())) continue;
            if (!player.getWorld().equals(at.getWorld()) || player.getLocation().distanceSquared(at) > 24 * 24) continue;
            refreshWall(player);
        }
    }

    private void refreshWall(Player player) {
        if (!shownWalls.containsKey(player.getUniqueId())) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> resendWall(player));
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> resendWall(player), 3L);
    }

    private void resendWall(Player player) {
        Set<Location> wall = shownWalls.get(player.getUniqueId());
        if (!player.isOnline() || wall == null) return;

        BlockData fake = wallData();
        for (Location location : wall) player.sendBlockChange(location, fake);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        lastOutside.remove(id);
        lastMessage.remove(id);
        shownWalls.remove(id);
        wallBuild.remove(id);
    }

    private BlockData wallData() {
        String name = plugin.getConfig().getString("combat.spawn-zone.wall.material", "RED_STAINED_GLASS");
        Material material = Material.matchMaterial(name == null ? "" : name);
        if (material == null || !material.isBlock()) material = Material.RED_STAINED_GLASS;
        return material.createBlockData();
    }

    /**
     * Every tick: shows players in combat the border of the zone as blocks, and hides it again when it isn't needed.
     * Working out the border walks the blocks around the player, so it is only redone when the player steps onto a
     * new block, their combat state changes, or the periodic resend comes around (which also picks up anything placed
     * or broken in the zone meanwhile); otherwise the wall already shown is left alone.
     */
    private void updateWalls() {
        boolean enabled = active() && plugin.getConfig().getBoolean("combat.spawn-zone.wall.enabled", true);
        wallTicks++;
        boolean resend = wallTicks % 10 == 0; // keeps the client copy alive; new blocks are sent the tick they appear
        BlockData fake = null;

        for (Player player : plugin.getServer().getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            Set<Location> old = shownWalls.getOrDefault(id, Set.of());

            boolean inCombat = enabled && blocked(player);
            Location at = player.getLocation();
            WallBuild build = new WallBuild(at.getBlockX(), at.getBlockY(), at.getBlockZ(), inCombat);

            Set<Location> wanted;
            if (build.equals(wallBuild.get(id)) && !resend) {
                wanted = old;
            } else {
                wanted = inCombat ? wallAround(player) : Set.of();
                wallBuild.put(id, build);
            }
            if (old.isEmpty() && wanted.isEmpty()) continue;

            if (fake == null) fake = wallData();
            for (Location location : old) {
                if (wanted.contains(location)) continue;
                restore(player, location);
            }
            for (Location location : wanted) {
                if (resend || !old.contains(location)) player.sendBlockChange(location, fake);
            }

            if (wanted.isEmpty()) shownWalls.remove(id);
            else shownWalls.put(id, wanted);
        }
    }

    private void clearWall(Player player) {
        Set<Location> old = shownWalls.remove(player.getUniqueId());
        if (old == null) return;
        for (Location location : old) restore(player, location);
    }

    private void restore(Player player, Location location) {
        World world = location.getWorld();
        if (world == null || !world.equals(player.getWorld())) return;
        if (!world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) return;
        player.sendBlockChange(location, location.getBlock().getBlockData());
    }

    /**
     * The blocks just inside the zone's border near an outside player, where there is only air. They are sent as
     * fake blocks, so the player's own client stops them at the wall, and the wind charges they throw pass through.
     */
    private Set<Location> wallAround(Player player) {
        Location at = player.getLocation();
        if (zone.contains(at)) return Set.of();

        int range = Math.max(2, plugin.getConfig().getInt("combat.spawn-zone.wall.distance", 6));
        if (!zone.isNear(at, range + 1)) return Set.of();

        World world = at.getWorld();
        int px = at.getBlockX();
        int py = at.getBlockY();
        int pz = at.getBlockZ();
        int minY = Math.max(world.getMinHeight(), py - 3);
        int maxY = Math.min(world.getMaxHeight() - 1, py + 4);

        Set<Location> wall = new HashSet<>();
        for (int x = px - range; x <= px + range; x++) {
            for (int z = pz - range; z <= pz + range; z++) {
                int dx = x - px;
                int dz = z - pz;
                if (dx * dx + dz * dz > range * range) continue;
                if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;

                for (int y = minY; y <= maxY; y++) {
                    if (!zone.contains(new Location(world, x, y, z)) || !isBorder(world, x, y, z)) continue;
                    Block block = world.getBlockAt(x, y, z);
                    if (block.isPassable() && !block.isLiquid()) wall.add(block.getLocation());
                }
            }
        }
        return wall;
    }

    /** A block of the zone with at least one side facing outside it. */
    private boolean isBorder(World world, int x, int y, int z) {
        return !zone.contains(new Location(world, x + 1, y, z)) || !zone.contains(new Location(world, x - 1, y, z))
                || !zone.contains(new Location(world, x, y, z + 1)) || !zone.contains(new Location(world, x, y, z - 1))
                || !zone.contains(new Location(world, x, y + 1, z)) || !zone.contains(new Location(world, x, y - 1, z));
    }
}
