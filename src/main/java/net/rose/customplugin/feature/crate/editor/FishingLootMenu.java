package net.rose.customplugin.feature.crate.editor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.feature.fishing.FishingLoot;
import net.rose.customplugin.feature.fishing.LootEntry;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The fishing loot table (/fishLootable). Add an entry by clicking an item in your own inventory (or dropping the
 * item you hold on the screen); a crate key is saved as "a key of that crate". Click an entry to type its chance.
 */
final class FishingLootMenu extends Menu {

    private static final int PAGE_SIZE = 45;

    private final FishingLoot loot;
    private int page;

    FishingLootMenu(CrateEditor editor, Player player, int page) {
        super(editor, player, 54, Component.text("Fishing loot", NamedTextColor.DARK_GRAY));
        this.loot = editor.fishing();
        this.page = page;
    }

    @Override
    protected void render() {
        int pages = Math.max(1, (loot.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        page = Math.max(0, Math.min(page, pages - 1));

        for (int slot = 0; slot < PAGE_SIZE; slot++) {
            int index = page * PAGE_SIZE + slot;
            if (index >= loot.size()) break;
            set(slot, shown(loot.get(index)), e -> click(e, index));
        }

        fill(PAGE_SIZE, 54, filler());
        if (page > 0) set(45, icon(Material.ARROW, "Previous page", NamedTextColor.YELLOW), e -> {
            page--;
            refresh();
        });
        if (page < pages - 1) set(53, icon(Material.ARROW, "Next page", NamedTextColor.YELLOW), e -> {
            page++;
            refresh();
        });
        set(47, icon(Material.WRITABLE_BOOK, line("How this works", NamedTextColor.GOLD), List.of(
                line("Every catch becomes ONE of these.", NamedTextColor.GRAY),
                Component.empty(),
                line("Add: click an item in your inventory,", NamedTextColor.GRAY),
                line("or drop the item you hold on this screen.", NamedTextColor.GRAY),
                line("(Crate keys are saved as keys of their crate.)", NamedTextColor.GRAY),
                Component.empty(),
                line("On an entry:", NamedTextColor.GRAY),
                line("Left-click: type its chance in %", NamedTextColor.GRAY),
                line("Right-click: type how many (3 or 1-8)", NamedTextColor.GRAY),
                line("Q (drop key): remove it", NamedTextColor.GRAY))));
        set(49, icon(Material.ARROW, "Back", NamedTextColor.YELLOW), e -> editor.openList(player));
        set(51, icon(Material.TNT, "Reset to defaults", NamedTextColor.RED,
                line("Shift-click to replace the whole table", NamedTextColor.GRAY),
                line("with the default one", NamedTextColor.GRAY)), e -> {
            if (!e.isShiftClick()) return;
            loot.resetToDefaults();
            player.sendMessage(Component.text("Fishing loot reset to the default table.", NamedTextColor.GREEN));
            refresh();
        });
    }

    private ItemStack shown(LootEntry entry) {
        ItemStack item = loot.display(entry);
        ItemMeta meta = item.getItemMeta();
        List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
        lore.add(Component.empty());
        if (loot.usable(entry)) {
            lore.add(line("Chance: " + chanceText(loot.chancePercent(entry)) + "%  (weight " + trim(entry.weight()) + ")",
                    NamedTextColor.YELLOW));
        } else {
            lore.add(line("No crate called '" + entry.crateId() + "': can't be caught", NamedTextColor.RED));
            lore.add(line("Make it with /crate create " + entry.crateId(), NamedTextColor.RED));
        }
        lore.add(line("Amount: " + entry.amountText(), NamedTextColor.GRAY));
        lore.add(line("Left: chance, Right: amount, Q: remove", NamedTextColor.DARK_GRAY));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private void click(InventoryClickEvent event, int index) {
        if (!event.getCursor().isEmpty()) {
            add(event.getCursor());
            return;
        }
        LootEntry entry = loot.get(index);
        switch (event.getClick()) {
            case LEFT, SHIFT_LEFT, MIDDLE -> {
                if (!loot.usable(entry)) {
                    player.sendMessage(Component.text("Make the crate '" + entry.crateId() + "' first (/crate create "
                            + entry.crateId() + ").", NamedTextColor.RED));
                    return;
                }
                editor.anvil().ask(player, "Chance in % (e.g. 0.5 or 2.37)", chanceText(loot.chancePercent(entry)),
                        this::checkChance, answer -> {
                            applyChance(index, parsePercent(answer));
                            open();
                        }, this::open);
            }
            case RIGHT, SHIFT_RIGHT -> editor.anvil().ask(player, "How many (3 or 1-8)", entry.amountText(),
                    answer -> FishingLoot.parseAmount(answer) == null ? "Type a number from 1 to 64, or a range like 1-8." : null,
                    answer -> {
                        int[] range = FishingLoot.parseAmount(answer);
                        if (range != null && index < loot.size()) {
                            loot.set(index, loot.get(index).withAmount(range[0], range[1]));
                        }
                        open();
                    }, this::open);
            case DROP, CONTROL_DROP -> {
                loot.remove(index);
                refresh();
            }
            default -> {
            }
        }
    }

    /** What is wrong with the typed chance, or null if it can be used. */
    private String checkChance(String text) {
        if (otherWeight(-1) <= 0) return "This is the only entry that can be caught, so it is always 100%. Add another first.";
        return parsePercent(text) == null ? "Type a number between 0 and 100, like 0.5 or 2.37." : null;
    }

    /** The weight of every entry that can be caught, except the one at {@code skip}. */
    private double otherWeight(int skip) {
        double others = 0;
        for (int i = 0; i < loot.size(); i++) {
            if (i == skip) continue;
            LootEntry other = loot.get(i);
            if (loot.usable(other)) others += other.weight();
        }
        return others;
    }

    /** The percent typed (a comma or a % sign is fine), or null if it is not above 0 and below 100. */
    private static Double parsePercent(String text) {
        if (text == null) return null;
        String cleaned = text.trim().replace(',', '.');
        if (cleaned.endsWith("%")) cleaned = cleaned.substring(0, cleaned.length() - 1).trim();
        try {
            double value = Double.parseDouble(cleaned);
            return Double.isFinite(value) && value > 0 && value < 100 ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Gives the entry this chance by setting its weight, so the other entries keep their weights and their chances
     * between each other (they share what is left).
     */
    private void applyChance(int index, Double percent) {
        if (percent == null || index >= loot.size()) return;
        double others = otherWeight(index);
        if (others <= 0) return;
        loot.set(index, loot.get(index).withWeight(percent / (100.0 - percent) * others));
        player.sendMessage(Component.text("Chance set to " + chanceText(percent) + "%.", NamedTextColor.GREEN));
    }

    private static String chanceText(double percent) {
        String text = String.format(Locale.ROOT, "%.2f", percent);
        return text.contains(".") ? text.replaceAll("0+$", "").replaceAll("\\.$", "") : text;
    }

    private void add(ItemStack item) {
        if (item == null || item.isEmpty()) return;
        loot.add(item);
        page = Integer.MAX_VALUE; // jump to the page the new entry is on
        refresh();
    }

    @Override
    protected void onEmptyTop(InventoryClickEvent event) {
        add(event.getCursor());
    }

    @Override
    protected void onBottom(InventoryClickEvent event) {
        add(event.getCurrentItem());
    }
}
