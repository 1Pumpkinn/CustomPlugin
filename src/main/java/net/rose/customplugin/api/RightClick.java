package net.rose.customplugin.api;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Common right-click checks. Use {@code EventPriority.HIGH} without {@code ignoreCancelled}, since air clicks
 * arrive cancelled.
 *
 * <pre>{@code
 * if (!RightClick.isUse(event) || !weapon.isWeapon(event.getItem())) return;
 * if (RightClick.yieldsToBlock(event)) return; // let chests and doors work
 * event.setCancelled(true);
 * ...
 * }</pre>
 */
public final class RightClick {

    private RightClick() {
    }

    /** Right-click where item use isn't denied. */
    public static boolean isUse(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return false;
        if (event.useItemInHand() == Event.Result.DENY) return false;

        EquipmentSlot hand = event.getHand();
        return hand == EquipmentSlot.HAND || hand == EquipmentSlot.OFF_HAND;
    }

    /** Clicking a usable block without sneaking. */
    public static boolean yieldsToBlock(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        return event.getAction() == Action.RIGHT_CLICK_BLOCK
                && !player.isSneaking()
                && event.getClickedBlock() != null
                && event.getClickedBlock().getType().isInteractable();
    }
}
