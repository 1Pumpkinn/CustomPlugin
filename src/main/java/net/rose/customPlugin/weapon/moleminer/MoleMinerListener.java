package net.rose.customPlugin.weapon.moleminer;

import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.target.Aim;
import net.rose.customPlugin.spawn.AbilityZone;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Moler Miner.
 * <ul>
 *   <li>Passive (/toggle mole): breaking a block also breaks the one right behind it in the direction you mine, so you tunnel in a straight line.</li>
 *   <li>F: the player you aim at is trapped for a few seconds: a cobweb at their head and a pressure plate at their
 *       feet (real blocks that are put back afterwards; nobody can break them in the meantime).</li>
 * </ul>
 */
public final class MoleMinerListener extends AbilityListener<MoleMiner> {

    private static final String TRAP_ID = "mole_trap";
    private static final long TRAP_COOLDOWN_MS = 30_000;
    private static final double TRAP_RANGE = 30.0;
    private static final double AIM_RAY_SIZE = 0.6;
    private static final long TRAP_TICKS = 100; // 5 seconds
    private static final float MAX_HARDNESS = 50f;

    private final NamespacedKey moleKey;
    /** Players whose own extra block is being broken right now (the break fires BlockBreakEvent again). */
    private final Set<UUID> breaking = new HashSet<>();
    /** Trap blocks currently placed, by position -> the type that was put there. */
    private final Map<Location, Material> trapBlocks = new HashMap<>();
    private final Set<Trap> traps = new HashSet<>();

    private final class Trap {
        private final List<Location> blocks = new ArrayList<>();
        private BukkitTask task;
    }

    public MoleMinerListener(WeaponContext context, MoleMiner weapon) {
        super(context, weapon);
        this.moleKey = key("mole_mining");
    }

    // ------------------------------------------------------------------ Passive: 1x2

    /** Flips 1x2 mining for the player (kept on the player). Returns the new state. */
    public boolean toggle(Player player) {
        boolean on = !isMole(player);
        if (on) {
            player.getPersistentDataContainer().set(moleKey, PersistentDataType.BYTE, (byte) 1);
        } else {
            player.getPersistentDataContainer().remove(moleKey);
        }
        return on;
    }

    private boolean isMole(Player player) {
        return player.getPersistentDataContainer().has(moleKey, PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (breaking.contains(player.getUniqueId())) return;
        if (!isMole(player) || !weapon.isWeapon(player.getInventory().getItemInMainHand())) return;
        if (limitDisabled(player, EquipmentSlot.HAND)) return; // the weapon limit disabled it
        if (AbilityZone.contains(player)) return; // passives are off in the spawn zone

        Block block = event.getBlock();
        Block extra = extraBlock(player, block);
        if (extra == null || !canBreak(extra)) return;

        breaking.add(player.getUniqueId());
        try {
            player.breakBlock(extra);
        } finally {
            breaking.remove(player.getUniqueId());
        }
    }

    /**
     * The second block of the 1x2: the one straight behind the mined block, in the direction you are mining, so the
     * tunnel is a straight line (into a wall it goes deeper, into the floor it goes down).
     */
    private Block extraBlock(Player player, Block block) {
        RayTraceResult hit = player.rayTraceBlocks(8.0);
        if (hit != null && hit.getHitBlock() != null && hit.getHitBlock().equals(block) && hit.getHitBlockFace() != null) {
            return block.getRelative(hit.getHitBlockFace().getOppositeFace());
        }

        Vector look = player.getEyeLocation().getDirection();
        double ax = Math.abs(look.getX());
        double ay = Math.abs(look.getY());
        double az = Math.abs(look.getZ());
        BlockFace along;
        if (ay >= ax && ay >= az) {
            along = look.getY() >= 0 ? BlockFace.UP : BlockFace.DOWN;
        } else if (ax >= az) {
            along = look.getX() >= 0 ? BlockFace.EAST : BlockFace.WEST;
        } else {
            along = look.getZ() >= 0 ? BlockFace.SOUTH : BlockFace.NORTH;
        }
        return block.getRelative(along);
    }

    private boolean canBreak(Block block) {
        Material type = block.getType();
        if (type.isAir() || block.isLiquid()) return false;
        float hardness = type.getHardness();
        if (hardness < 0 || hardness > MAX_HARDNESS) return false; // bedrock, barriers, obsidian-and-harder
        if (trapBlocks.containsKey(block.getLocation())) return false;
        if (AbilityZone.contains(block.getLocation())) return false;
        BlockState state = block.getState();
        return !(state instanceof TileState); // chests, spawners, signs... are left alone
    }

    // ------------------------------------------------------------------ Offhand: trap

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (!ready(player, TRAP_ID)) return;

        LivingEntity target = Aim.lookedAt(player, TRAP_RANGE, AIM_RAY_SIZE);
        if (target == null) {
            player.sendActionBar(Component.text("Aim at a player to trap them", NamedTextColor.RED));
            return;
        }
        if (!trap(target)) {
            player.sendActionBar(Component.text("No room to trap them there", NamedTextColor.RED));
            return;
        }
        startCooldown(player, TRAP_ID, "Mole Trap", BossBar.Color.PURPLE, TRAP_COOLDOWN_MS);
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_ROOTED_DIRT_BREAK, 1f, 0.7f);
    }

    /** Cobweb at the target's head, pressure plate at its feet. False if neither fits. */
    private boolean trap(LivingEntity target) {
        Block feet = target.getLocation().getBlock();
        Block head = feet.getRelative(BlockFace.UP);
        Trap trap = new Trap();

        if (isFree(head)) {
            place(trap, head, Material.COBWEB);
        }
        if (isFree(feet) && feet.getRelative(BlockFace.DOWN).getType().isSolid()) {
            place(trap, feet, Material.SPRUCE_PRESSURE_PLATE);
        }
        if (trap.blocks.isEmpty()) return false;

        Location at = target.getLocation().add(0, 1, 0);
        target.getWorld().spawnParticle(Particle.ITEM_COBWEB, at, 20, 0.3, 0.5, 0.3, 0.0);
        target.getWorld().playSound(at, Sound.BLOCK_COBWEB_PLACE, 1f, 1f);

        traps.add(trap);
        trap.task = plugin.getServer().getScheduler().runTaskLater(plugin, () -> release(trap), TRAP_TICKS);
        return true;
    }

    private boolean isFree(Block block) {
        return block.getType().isAir() && !AbilityZone.contains(block.getLocation());
    }

    private void place(Trap trap, Block block, Material type) {
        block.setType(type, false);
        trapBlocks.put(block.getLocation(), type);
        trap.blocks.add(block.getLocation());
    }

    /** Puts the trap's blocks back to air (only if they are still what was placed). */
    private void release(Trap trap) {
        if (!traps.remove(trap)) return;
        if (trap.task != null) trap.task.cancel();
        for (Location location : trap.blocks) {
            Material placed = trapBlocks.remove(location);
            Block block = location.getBlock();
            if (placed != null && block.getType() == placed) block.setType(Material.AIR, false);
        }
        trap.blocks.clear();
    }

    // The trap's blocks can't be broken, blown up or pushed while they are up.

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTrapBreak(BlockBreakEvent event) {
        if (trapBlocks.containsKey(event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(block -> trapBlocks.containsKey(block.getLocation()));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> trapBlocks.containsKey(block.getLocation()));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        for (Block block : event.getBlocks()) {
            if (trapBlocks.containsKey(block.getLocation())) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        for (Block block : event.getBlocks()) {
            if (trapBlocks.containsKey(block.getLocation())) {
                event.setCancelled(true);
                return;
            }
        }
    }

    /** Removes every trap block (plugin disabling), so none is left in the world. */
    public void shutdown() {
        for (Trap trap : new ArrayList<>(traps)) release(trap);
        trapBlocks.clear();
        breaking.clear();
    }
}
