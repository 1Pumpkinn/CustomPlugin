package net.rose.customPlugin.weapon.axeblade;

import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Axe Blade cobwebs: how fast a cobweb breaks is the Axe Blade's tool component (see {@link AxeBlade#finish}), the
 * same way a sword breaks it. What a netherite axe lacks is the drop, because the cobweb's loot table only gives string
 * to swords and shears, so this adds the string. F is left alone.
 */
public final class AxeBladeListener extends AbilityListener<AxeBlade> {

    public AxeBladeListener(WeaponContext context, AxeBlade weapon) {
        super(context, weapon);
    }

    @Override
    protected boolean usesOffhand() {
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (block.getType() != Material.COBWEB || !event.isDropItems()) return;
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE) return;
        if (!weapon.isWeapon(player.getInventory().getItemInMainHand())) return;
        if (limitDisabled(player, EquipmentSlot.HAND)) return; // the weapon limit disabled it

        event.setDropItems(false);
        block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), new ItemStack(Material.STRING));
    }
}
