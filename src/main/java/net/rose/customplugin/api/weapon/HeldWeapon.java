package net.rose.customplugin.api.weapon;

import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.logging.Level;

/**
 * A weapon taken from a hand to be thrown, restorable if the throw fails.
 *
 * <pre>{@code
 * HeldWeapon held = HeldWeapon.take(player, hand, weapon);
 * if (held == null) return;
 * try {
 *     launch(held.item(), held.slot());
 * } catch (Throwable t) {
 *     held.restoreAfterFailure(player, plugin, t);
 * }
 * }</pre>
 */
public record HeldWeapon(ItemStack item, int slot, CustomWeapon weapon) {

    public static final int OFFHAND_SLOT = 40;

    /** Takes the weapon from the hand, or returns null. */
    public static HeldWeapon take(Player player, EquipmentSlot hand, CustomWeapon weapon) {
        PlayerInventory inventory = player.getInventory();
        int slot = hand == EquipmentSlot.OFF_HAND ? OFFHAND_SLOT : inventory.getHeldItemSlot();
        ItemStack held = inventory.getItem(slot);
        if (!weapon.isWeapon(held)) return null;

        ItemStack thrown = held.clone();
        thrown.setAmount(1);
        inventory.setItem(slot, null);
        return new HeldWeapon(thrown, slot, weapon);
    }

    /** Puts it back. */
    public void restore(Player player) {
        player.getInventory().setItem(slot, item);
    }

    /** Logs the failure and restores. */
    public void restoreAfterFailure(Player player, JavaPlugin plugin, Throwable cause) {
        plugin.getLogger().log(Level.SEVERE, "Could not throw the " + weapon.displayName(), cause);
        restore(player);
    }
}
