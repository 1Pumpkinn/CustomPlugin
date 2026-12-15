package net.rose.customPlugin.crate;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.util.ColorText;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * Crate blocks and keys in the world: right-click a crate block holding its key to open it, left-click to see the
 * rewards. Crate blocks can't be broken, blown up or pushed (remove one with /crate unset), and keys can't be placed.
 */
public final class CrateListener implements Listener {

    private static final String USE = "customplugin.crate.use";

    private final CrateManager crates;
    private final CrateOpener opener;

    public CrateListener(CrateManager crates, CrateOpener opener) {
        this.crates = crates;
        this.opener = opener;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.LEFT_CLICK_BLOCK) return;

        Block block = event.getClickedBlock();
        Crate crate = crates.at(block);
        if (crate == null) return;

        // the crate block does nothing else (no chest opening, no placing against it), with either hand
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;

        Player player = event.getPlayer();
        if (!player.hasPermission(USE)) {
            player.sendMessage(Component.text("You can't use crates.", NamedTextColor.RED));
            return;
        }

        if (action == Action.LEFT_CLICK_BLOCK) {
            opener.preview(player, crate);
            return;
        }

        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!crates.isKeyOf(hand, crate)) {
            player.sendMessage(Component.text("You need a ", NamedTextColor.RED).append(ColorText.parse(crate.keyName()))
                    .append(Component.text(" to open this crate. Left-click to see the rewards.", NamedTextColor.RED)));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1f);
            return;
        }
        if (crate.rewards().isEmpty()) {
            player.sendMessage(Component.text("This crate has no rewards yet.", NamedTextColor.RED));
            return;
        }
        if (opener.isOpening(player)) {
            player.sendMessage(Component.text("You are already opening a crate.", NamedTextColor.RED));
            return;
        }

        // take the key, then spin; if the spin can't start the key goes straight back
        ItemStack left = hand.clone();
        left.setAmount(hand.getAmount() - 1);
        player.getInventory().setItemInMainHand(left.getAmount() <= 0 ? null : left);
        if (!opener.open(player, crate, block.getLocation().add(0.5, 0.5, 0.5))) {
            ItemStack back = crates.createKey(crate, 1);
            for (ItemStack extra : player.getInventory().addItem(back).values()) {
                player.getWorld().dropItem(player.getLocation(), extra);
            }
        }
    }

    // ---- crate blocks stay where they are ---------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Crate crate = crates.at(event.getBlock());
        if (crate == null) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (player.hasPermission("customplugin.crate.admin")) {
            player.sendMessage(Component.text("That is a crate block. Look at it and use /crate unset first.", NamedTextColor.YELLOW));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(block -> crates.at(block) != null);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> crates.at(block) != null);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        for (Block block : event.getBlocks()) {
            if (crates.at(block) != null) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        for (Block block : event.getBlocks()) {
            if (crates.at(block) != null) {
                event.setCancelled(true);
                return;
            }
        }
    }

    /** Keys are tripwire hooks, so they would otherwise be placeable. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (event.getItemInHand().getType() == Material.TRIPWIRE_HOOK && crates.isKey(event.getItemInHand())) {
            event.setCancelled(true);
        }
    }
}
