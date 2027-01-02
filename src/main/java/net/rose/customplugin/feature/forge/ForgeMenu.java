package net.rose.customplugin.feature.forge;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customplugin.api.enchant.EnchantRegistry;
import net.rose.customplugin.api.enchant.EnchantRoller;
import net.rose.customplugin.api.enchant.EnchantStorage;
import net.rose.customplugin.api.enchant.EnchantTarget;
import net.rose.customplugin.api.enchant.RolledEnchant;
import net.rose.customplugin.api.registry.Customs;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * The forge: click two of the same weapon or armor piece in your inventory, then the anvil. The first gets newly rolled enchants
 * (replacing its old forge enchants) and the second is used up.
 *
 * <p>The weapons never leave the player's inventory: the menu only remembers their slots and shows copies, so closing
 * it, logging out or a crash can't lose or duplicate anything.
 */
public final class ForgeMenu implements Listener {

    private static final int SIZE = 27;
    private static final int[] INPUT_SLOTS = {11, 15};
    private static final int FORGE_SLOT = 13;
    private static final int RESULT_SLOT = 22;

    /** A chosen weapon: its inventory slot and what was there when it was chosen. */
    private record Choice(int slot, ItemStack snapshot) {
    }

    private static final class Holder implements InventoryHolder {
        /** [0] is kept and enchanted, [1] is used up. */
        private final Choice[] chosen = new Choice[2];
        private ItemStack result;
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final Customs customs;
    private final EnchantRegistry registry;
    private final EnchantRoller roller;
    private final EnchantStorage storage;

    public ForgeMenu(Customs customs, EnchantRegistry registry, EnchantRoller roller, EnchantStorage storage) {
        this.customs = customs;
        this.registry = registry;
        this.roller = roller;
        this.storage = storage;
    }

    public void open(Player player) {
        Holder holder = new Holder();
        holder.inventory = Bukkit.createInventory(holder, SIZE, Component.text("Forge", NamedTextColor.DARK_GRAY));
        render(holder);
        player.openInventory(holder.inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClick() != ClickType.LEFT && event.getClick() != ClickType.RIGHT
                && event.getClick() != ClickType.SHIFT_LEFT) return;

        if (event.getClickedInventory() instanceof PlayerInventory) {
            choose(player, holder, event.getSlot());
        } else if (holder.inventory.equals(event.getClickedInventory())) {
            if (event.getSlot() == FORGE_SLOT) {
                forge(player, holder);
            } else if (event.getSlot() == INPUT_SLOTS[0]) {
                holder.chosen[0] = null;
                render(holder);
            } else if (event.getSlot() == INPUT_SLOTS[1]) {
                holder.chosen[1] = null;
                render(holder);
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) event.setCancelled(true);
    }

    private void choose(Player player, Holder holder, int slot) {
        ItemStack item = player.getInventory().getItem(slot);
        if (item == null || item.isEmpty()) return;

        // clicking a chosen weapon again takes it back out
        for (int i = 0; i < holder.chosen.length; i++) {
            if (holder.chosen[i] != null && holder.chosen[i].slot() == slot) {
                holder.chosen[i] = null;
                render(holder);
                return;
            }
        }

        if (!isWeapon(item) || item.getAmount() != 1) {
            deny(player, "Only weapons, tools and armor can go in the forge.");
            return;
        }
        int free = holder.chosen[0] == null ? 0 : holder.chosen[1] == null ? 1 : -1;
        if (free == -1) {
            deny(player, "The forge is full. Click an item in it to take it out.");
            return;
        }
        Choice other = holder.chosen[1 - free];
        if (other != null && !sameWeapon(item, other.snapshot())) {
            deny(player, "Both items must be the same.");
            return;
        }
        holder.chosen[free] = new Choice(slot, item.clone());
        holder.result = null;
        render(holder);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
    }

    private void forge(Player player, Holder holder) {
        Choice kept = holder.chosen[0];
        Choice used = holder.chosen[1];
        if (kept == null || used == null) {
            deny(player, "Put two of the same item in the forge.");
            return;
        }

        PlayerInventory inventory = player.getInventory();
        // something may have moved or changed them since they were chosen
        if (!unchanged(inventory, kept) || !unchanged(inventory, used)) {
            Arrays.fill(holder.chosen, null);
            render(holder);
            deny(player, "Your items changed, choose them again.");
            return;
        }

        ItemStack weapon = kept.snapshot().clone();
        List<RolledEnchant> rolled = roller.roll(weapon);
        if (rolled.isEmpty()) {
            deny(player, "No forge enchants fit this item yet.");
            return;
        }
        storage.set(weapon, rolled);
        inventory.setItem(kept.slot(), weapon);
        inventory.setItem(used.slot(), null);

        Arrays.fill(holder.chosen, null);
        holder.result = weapon.clone();
        render(holder);

        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 1f, 1f);
        player.sendMessage(Component.text("You forged:", NamedTextColor.GREEN));
        for (RolledEnchant enchant : rolled) {
            player.sendMessage(Component.text(" " + enchant.enchant().rarity().displayName() + ": "
                    + enchant.enchant().displayName() + " (level " + enchant.level() + ")",
                    enchant.enchant().rarity().color()));
        }
    }

    private void render(Holder holder) {
        ItemStack filler = item(Material.BLACK_STAINED_GLASS_PANE, Component.empty(), List.of());
        filler.editMeta(meta -> meta.setHideTooltip(true));
        for (int slot = 0; slot < SIZE; slot++) holder.inventory.setItem(slot, filler);

        holder.inventory.setItem(INPUT_SLOTS[0], holder.chosen[0] != null ? holder.chosen[0].snapshot()
                : item(Material.LIME_STAINED_GLASS_PANE, line("Item to enchant", NamedTextColor.GREEN),
                List.of(line("Click an item in your inventory", NamedTextColor.GRAY))));
        holder.inventory.setItem(INPUT_SLOTS[1], holder.chosen[1] != null ? holder.chosen[1].snapshot()
                : item(Material.RED_STAINED_GLASS_PANE, line("Item to use up", NamedTextColor.RED),
                List.of(line("Must be the same item", NamedTextColor.GRAY))));

        holder.inventory.setItem(FORGE_SLOT, item(Material.ANVIL, line("Forge", NamedTextColor.GOLD), List.of(
                line("Rolls 1 to " + EnchantRoller.MAX_ENCHANTS + " enchants", NamedTextColor.GRAY),
                line("Replaces old forge enchants", NamedTextColor.GRAY),
                line("The second item is destroyed", NamedTextColor.RED))));

        if (holder.result != null) holder.inventory.setItem(RESULT_SLOT, holder.result);
    }

    private boolean isWeapon(ItemStack item) {
        // plain music discs can't be thrown, so they don't count; custom discs pass the registry check
        return Arrays.stream(EnchantTarget.values())
                .anyMatch(target -> target != EnchantTarget.DISC && target.matches(item.getType()))
                || !registry.applicableTo(item).isEmpty();
    }

    /** The same custom weapon, or the same plain material. */
    private boolean sameWeapon(ItemStack first, ItemStack second) {
        String firstId = weaponId(first);
        return Objects.equals(firstId, weaponId(second))
                && (firstId != null || first.getType() == second.getType());
    }

    private String weaponId(ItemStack item) {
        Customs.WeaponInfo info = customs.identify(item);
        return info == null ? null : info.id();
    }

    private static boolean unchanged(PlayerInventory inventory, Choice choice) {
        return choice.snapshot().equals(inventory.getItem(choice.slot()));
    }

    private static void deny(Player player, String message) {
        player.sendMessage(Component.text(message, NamedTextColor.RED));
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
    }

    private static ItemStack item(Material material, Component name, List<Component> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(name);
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }
}
