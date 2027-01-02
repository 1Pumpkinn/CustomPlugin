package net.rose.customplugin.feature.forge.enchant;

import net.rose.customplugin.api.enchant.CustomEnchant;
import net.rose.customplugin.api.enchant.EnchantRarity;
import net.rose.customplugin.api.enchant.EnchantStorage;
import net.rose.customplugin.api.enchant.EnchantTarget;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Common, pickaxes and axes: mining an ore with a pickaxe takes the whole vein, and chopping a tree with an axe fells
 * it from the chopped log upwards, one layer at a time. Extra blocks are broken as the player, so protection, Fortune,
 * Silk Touch and durability apply to each.
 */
public final class MinersTouch extends CustomEnchant {

    private static final int MAX_ORES = 64;
    private static final int MAX_LOGS = 128;
    private static final long TICKS_PER_LAYER = 3;

    /** Players whose break right now comes from this enchant. */
    private static final Set<UUID> BREAKING = new HashSet<>();

    /** Logs waiting to fall, so one tree isn't felled twice. */
    private final Set<Block> queued = new HashSet<>();

    public MinersTouch() {
        super("miners_touch", "Miner's Touch", EnchantRarity.COMMON, 1, EnchantTarget.PICKAXE, EnchantTarget.AXE);
    }

    /** For other block-break effects, which shouldn't trigger on every block of a vein or tree. */
    public static boolean isBreaking(Player player) {
        return BREAKING.contains(player.getUniqueId());
    }

    @Override
    public Listener createListener(JavaPlugin plugin) {
        EnchantStorage storage = Objects.requireNonNull(
                plugin.getServer().getServicesManager().load(EnchantStorage.class));

        return new Listener() {
            @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
            public void onBreak(BlockBreakEvent event) {
                Player player = event.getPlayer();
                if (isBreaking(player)) return;
                ItemStack tool = player.getInventory().getItemInMainHand();
                if (storage.level(tool, MinersTouch.this) == 0) return;

                Block block = event.getBlock();
                Material type = block.getType();
                if (BlockClusters.isOre(type) && EnchantTarget.PICKAXE.matches(tool.getType())) {
                    mineVein(player, block, type);
                } else if (BlockClusters.isLog(type) && EnchantTarget.AXE.matches(tool.getType())) {
                    fellTree(plugin, storage, player, block, type);
                }
            }
        };
    }

    private void mineVein(Player player, Block start, Material type) {
        List<Block> vein = BlockClusters.connected(start,
                block -> BlockClusters.sameOre(block.getType(), type), MAX_ORES);
        for (Block ore : vein) {
            // the pickaxe may break part way
            if (!EnchantTarget.PICKAXE.matches(player.getInventory().getItemInMainHand().getType())) return;
            breakAs(player, ore);
        }
    }

    private void fellTree(JavaPlugin plugin, EnchantStorage storage, Player player, Block start, Material type) {
        if (queued.contains(start)) return;
        List<Block> tree = BlockClusters.connected(start,
                block -> block.getType() == type && !queued.contains(block), MAX_LOGS);
        List<Block> checked = new ArrayList<>(tree);
        checked.add(start);
        if (!BlockClusters.isNaturalTree(checked)) return;

        // only from the chopped log up, lowest first
        List<Block> falling = new ArrayList<>(tree.stream().filter(log -> log.getY() >= start.getY()).toList());
        if (falling.isEmpty()) return;
        falling.sort(Comparator.comparingInt(Block::getY));
        queued.addAll(falling);

        int slot = player.getInventory().getHeldItemSlot();
        new BukkitRunnable() {
            private int next;

            @Override
            public void run() {
                // stops if they leave, die, switch away or the axe breaks
                ItemStack held = player.getInventory().getItemInMainHand();
                if (!player.isOnline() || player.isDead() || player.getInventory().getHeldItemSlot() != slot
                        || player.getWorld() != start.getWorld()
                        || storage.level(held, MinersTouch.this) == 0) {
                    stop();
                    return;
                }
                int layer = falling.get(next).getY();
                while (next < falling.size() && falling.get(next).getY() == layer) {
                    Block log = falling.get(next++);
                    queued.remove(log);
                    if (log.getType() == type) breakAs(player, log);
                }
                if (next >= falling.size()) stop();
            }

            private void stop() {
                falling.subList(next, falling.size()).forEach(queued::remove);
                cancel();
            }
        }.runTaskTimer(plugin, TICKS_PER_LAYER, TICKS_PER_LAYER);
    }

    /** Breaks the block as the player, with the sound and particles the client doesn't make by itself. */
    private void breakAs(Player player, Block block) {
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        BlockData data = block.getBlockData();
        BREAKING.add(player.getUniqueId());
        try {
            if (!player.breakBlock(block)) return; // protected
        } finally {
            BREAKING.remove(player.getUniqueId());
        }
        block.getWorld().spawnParticle(Particle.BLOCK, block.getLocation().add(0.5, 0.5, 0.5),
                20, 0.25, 0.25, 0.25, data);
        block.getWorld().playSound(block.getLocation().add(0.5, 0.5, 0.5),
                data.getSoundGroup().getBreakSound(), 1f, 0.8f);
    }
}
