package net.rose.customplugin.feature.combat;

import net.rose.customplugin.api.registry.Customs;
import net.rose.customplugin.feature.prestige.PrestigeStore;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * While a player is in combat they can't put custom weapons into an ender chest, a shulker box or a bundle (so a weapon
 * can't be stashed to dodge dropping it on death). Taking things out, and moving any other item, still works.
 */
public final class ContainerCombatListener implements Listener {

    private final CombatListener combat;
    private final Customs customs;

    public ContainerCombatListener(CombatListener combat, Customs customs) {
        this.combat = combat;
        this.customs = customs;
    }

    private boolean isWeapon(ItemStack stack) {
        return customs.identify(stack) != null;
    }

    /** Ender chests and shulker boxes are the inventories weapons can't be placed in (bundles are handled apart). */
    private static boolean isGuarded(Inventory inventory) {
        InventoryType type = inventory.getType();
        return type == InventoryType.ENDER_CHEST || type == InventoryType.SHULKER_BOX
                || inventory.getHolder() instanceof PrestigeStore.Vault;
    }

    /** A bundle, plain or dyed (BUNDLE, RED_BUNDLE...). */
    private static boolean isBundle(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getType().name().endsWith("BUNDLE");
    }

    private void deny(Player player) {
        player.sendActionBar(Component.text("You can't store weapons in combat",
                NamedTextColor.RED));
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!combat.isInCombat(player)) return;

        // Bundles: a weapon on the cursor clicked onto a bundle, or a bundle on the cursor clicked onto a weapon.
        if ((isBundle(event.getCurrentItem()) && isWeapon(event.getCursor()))
                || (isBundle(event.getCursor()) && isWeapon(event.getCurrentItem()))) {
            event.setCancelled(true);
            deny(player);
            return;
        }

        if (!isGuarded(event.getView().getTopInventory())) return;

        Inventory top = event.getView().getTopInventory();
        boolean clickedTop = event.getClickedInventory() != null && event.getClickedInventory().equals(top);
        boolean blocked = false;

        if (event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
            // Shift-click: a weapon in the player's own inventory would go into the chest.
            blocked = !clickedTop && isWeapon(event.getCurrentItem());
        } else if (clickedTop) {
            // Placing or swapping the cursor item into a chest slot.
            if (isWeapon(event.getCursor())) blocked = true;
            // Number key: the hotbar item swaps into the clicked chest slot.
            if (event.getClick() == ClickType.NUMBER_KEY && event.getHotbarButton() >= 0
                    && isWeapon(player.getInventory().getItem(event.getHotbarButton()))) blocked = true;
            // Offhand key (F) while hovering a chest slot.
            if (event.getClick() == ClickType.SWAP_OFFHAND && isWeapon(player.getInventory().getItemInOffHand())) {
                blocked = true;
            }
        }

        if (!blocked) return;
        event.setCancelled(true);
        deny(player);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!isGuarded(event.getView().getTopInventory())) return;
        if (!combat.isInCombat(player)) return;
        if (!isWeapon(event.getOldCursor())) return;

        int topSize = event.getView().getTopInventory().getSize();
        for (int slot : event.getRawSlots()) {
            if (slot < topSize) {
                event.setCancelled(true);
                deny(player);
                return;
            }
        }
    }
}
