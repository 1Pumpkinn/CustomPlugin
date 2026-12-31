package net.rose.customplugin.feature.limit;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * /weaponpoints: the weapons the player is carrying, what each one costs, which of them the weapon limit has
 * disabled, and whether the combo is within the points limit. Weapons are bought in /shop. Nothing in this menu can be taken or moved.
 */
public final class WeaponPointsMenu implements Listener {

    private static final int WEAPONS_PER_ROW = 7;
    private static final int MAX_INNER_ROWS = 4;

    private final WeaponLimit limit;

    /** One slot of the menu: a single weapon, or a whole set the player carries (then {@code carried} is null). */
    private record Entry(WeaponLimit.Carried carried, WeaponLimit.SetBonus set) {
    }

    /**
     * What the menu lists: every weapon, except that the pieces of a complete set are shown as one entry (where the
     * first piece was), so the set reads as the single bonus it costs instead of a few pieces with odd costs.
     */
    private static List<Entry> entries(WeaponLimit.Summary summary) {
        Set<Integer> inSet = new HashSet<>();
        for (WeaponLimit.SetBonus set : summary.sets()) {
            for (WeaponLimit.Carried piece : set.pieces()) inSet.add(piece.slot());
        }
        List<Entry> entries = new ArrayList<>();
        Set<WeaponLimit.SetBonus> placed = new HashSet<>();
        for (WeaponLimit.Carried carried : summary.weapons()) {
            if (!inSet.contains(carried.slot())) {
                entries.add(new Entry(carried, null));
                continue;
            }
            for (WeaponLimit.SetBonus set : summary.sets()) {
                if (set.pieces().contains(carried) && placed.add(set)) entries.add(new Entry(null, set));
            }
        }
        return entries;
    }

    /** Marks an inventory as this menu. */
    private static final class Holder implements InventoryHolder {
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    public WeaponPointsMenu(WeaponLimit limit) {
        this.limit = limit;
    }

    public void open(Player player) {
        WeaponLimit.Summary summary = limit.summarize(player);
        List<Entry> carried = entries(summary);
        int shown = Math.min(carried.size(), WEAPONS_PER_ROW * MAX_INNER_ROWS);

        int innerRows = Math.max(1, (shown + WEAPONS_PER_ROW - 1) / WEAPONS_PER_ROW);
        int rows = innerRows + 2;

        Holder holder = new Holder();
        Inventory inventory = Bukkit.createInventory(holder, rows * 9,
                Component.text("Weapon Points", NamedTextColor.DARK_GRAY));
        holder.inventory = inventory;

        ItemStack filler = filler();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler);
        }

        for (int i = 0; i < shown; i++) {
            int slot = (1 + i / WEAPONS_PER_ROW) * 9 + 1 + i % WEAPONS_PER_ROW;
            Entry entry = carried.get(i);
            inventory.setItem(slot, entry.set() != null ? setIcon(player, entry.set()) : icon(player, entry.carried()));
        }

        inventory.setItem(4, comboItem());
        inventory.setItem(inventory.getSize() - 5, statusItem(player, summary));

        player.openInventory(inventory);
    }

    /** Nothing can be taken out of, put into or moved around in the menu. */
    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }

    /** The weapon as the player has it, with what it costs and whether it is active. */
    private ItemStack icon(Player player, WeaponLimit.Carried carried) {
        ItemStack item = shown(player.getInventory().getItem(carried.slot()), carried);

        List<Component> lore = new ArrayList<>();
        if (item.lore() != null) lore.addAll(item.lore());
        lore.add(Component.empty());
        lore.add(line("Tier " + limit.tierOf(carried.weapon()), NamedTextColor.GOLD)
                .append(Component.text(" - " + format(carried.cost()), NamedTextColor.GRAY)));
        lore.add(carried.adminDisabled()
                ? line("Disabled by the server", NamedTextColor.RED)
                : carried.duplicate()
                ? line("Disabled: you already have one", NamedTextColor.RED)
                : carried.disabled()
                ? line("Disabled: over your weapon limit", NamedTextColor.RED)
                : line("Active", NamedTextColor.GREEN));
        item.lore(lore);
        if (carried.disabled()) {
            // Make a disabled weapon stand out at a glance: red "DISABLED" in front of its name.
            Component name = item.effectiveName().decoration(TextDecoration.BOLD, false);
            item.editMeta(meta -> meta.displayName(line("DISABLED ", NamedTextColor.RED)
                    .decoration(TextDecoration.BOLD, true)
                    .append(name)));
        }
        return item;
    }

    /**
     * A copy of the item to show for a carried weapon. A weapon that is hidden (the Bonegrinder's placeholder stands in
     * for it, see Customs.registerCoverTag) is not itself a weapon item and has no model, so it is shown as a
     * plain item with the weapon's name.
     */
    private ItemStack shown(ItemStack item, WeaponLimit.Carried carried) {
        if (item == null) return new ItemStack(Material.BARRIER);
        ItemStack copy = item.clone();
        if (limit.identify(copy) != null) return copy;
        copy.editMeta(meta -> {
            meta.setItemModel(null);
            meta.displayName(Component.text(carried.weapon().name(), carried.weapon().color())
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(Component.text("Hidden while using a two handed weapon", NamedTextColor.GRAY)
                    .decoration(TextDecoration.ITALIC, false)));
        });
        return copy;
    }

    /** A complete set as one item: the pieces it is made of and the points the whole set costs. */
    private ItemStack setIcon(Player player, WeaponLimit.SetBonus set) {
        ItemStack item = shown(player.getInventory().getItem(set.pieces().get(0).slot()), set.pieces().get(0));
        item.setAmount(1);

        List<Component> lore = new ArrayList<>();
        for (WeaponLimit.Carried piece : set.pieces()) {
            ItemStack stack = player.getInventory().getItem(piece.slot());
            Component name = stack == null ? Component.text(piece.weapon().name()) : shown(stack, piece).effectiveName();
            lore.add(line("- ", NamedTextColor.GRAY).append(name.decoration(TextDecoration.ITALIC, false)));
        }
        lore.add(Component.empty());
        lore.add(line("Full set bonus", NamedTextColor.GOLD)
                .append(Component.text(" - " + format(set.points()) + " for the whole set ("
                        + format(set.separately()) + " separately)", NamedTextColor.GRAY)));
        lore.add(line("Active", NamedTextColor.GREEN));
        item.lore(lore);
        item.editMeta(meta -> meta.displayName(line(set.name() + " (full set)", NamedTextColor.GREEN)));
        return item;
    }

    /** Green while the carried combo is within the limit, a barrier once it is over. */
    private ItemStack statusItem(Player player, WeaponLimit.Summary summary) {
        boolean over = limit.isLimited(player) && summary.total() > summary.max();
        ItemStack item = new ItemStack(over ? Material.BARRIER : Material.EMERALD);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("This combo is " + (over ? "not " : "") + "within the points limit "
                + summary.total() + "/" + summary.max(), over ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.WHITE)
                .decoration(TextDecoration.ITALIC, false));
        if (!limit.isLimited(player)) {
            meta.lore(List.of(line("You are not affected by the weapon limit", NamedTextColor.GRAY)));
        }
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack comboItem() {
        ItemStack item = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(line("Current Combo", NamedTextColor.WHITE));
        item.setItemMeta(meta);
        return item;
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private static ItemStack filler() {
        ItemStack item = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(" "));
        item.setItemMeta(meta);
        return item;
    }

    private static String format(int amount) {
        return amount + (amount == 1 ? " point" : " points");
    }
}
