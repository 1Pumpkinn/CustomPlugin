package net.rose.customplugin.feature.crate.editor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.feature.crate.Crate;
import net.rose.customplugin.feature.crate.CrateGuarantee;
import net.rose.customplugin.util.ColorText;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * The guaranteed rewards of a crate. Add one by clicking an item in your own inventory and typing the opening number;
 * click one to change it.
 */
final class GuaranteesMenu extends Menu {

    private static final int PAGE_SIZE = 45;

    private final Crate crate;
    private int page;

    GuaranteesMenu(CrateEditor editor, Player player, Crate crate, int page) {
        super(editor, player, 54, Component.text("Guarantees: ", NamedTextColor.DARK_GRAY).append(ColorText.parse(crate.name())));
        this.crate = crate;
        this.page = page;
    }

    @Override
    protected void render() {
        List<CrateGuarantee> all = crate.guarantees();
        int pages = Math.max(1, (all.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        page = Math.max(0, Math.min(page, pages - 1));

        for (int slot = 0; slot < PAGE_SIZE; slot++) {
            int index = page * PAGE_SIZE + slot;
            if (index >= all.size()) break;
            set(slot, shown(all.get(index)), e -> click(e, index));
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
                line("Add: click an item in your inventory,", NamedTextColor.GRAY),
                line("then type which opening gives it.", NamedTextColor.GRAY),
                Component.empty(),
                line("On a guarantee:", NamedTextColor.GRAY),
                line("Left/right-click: opening +1 / -1", NamedTextColor.GRAY),
                line("Shift-click: +10 / -10", NamedTextColor.GRAY),
                line("Middle-click: once <-> every Nth", NamedTextColor.GRAY),
                line("Q (drop key): remove it", NamedTextColor.GRAY))));
        set(49, icon(Material.ARROW, "Back", NamedTextColor.YELLOW), e -> new CrateMenu(editor, player, crate).open());
    }

    private ItemStack shown(CrateGuarantee guarantee) {
        ItemStack item = guarantee.item();
        ItemMeta meta = item.getItemMeta();
        List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
        lore.add(Component.empty());
        lore.add(line(guarantee.repeat() ? "Every " + guarantee.opens() + " openings" : "On opening #" + guarantee.opens(),
                NamedTextColor.YELLOW));
        lore.add(line("Click to change, Q to remove", NamedTextColor.DARK_GRAY));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private void click(InventoryClickEvent event, int index) {
        CrateGuarantee guarantee = crate.guarantees().get(index);
        switch (event.getClick()) {
            case LEFT -> replace(index, guarantee.opens() + 1, guarantee.repeat());
            case SHIFT_LEFT -> replace(index, guarantee.opens() + 10, guarantee.repeat());
            case RIGHT -> replace(index, guarantee.opens() - 1, guarantee.repeat());
            case SHIFT_RIGHT -> replace(index, guarantee.opens() - 10, guarantee.repeat());
            case MIDDLE -> replace(index, guarantee.opens(), !guarantee.repeat());
            case DROP, CONTROL_DROP -> {
                crate.guarantees().remove(index);
                editor.crates().save();
                refresh();
            }
            default -> {
            }
        }
    }

    private void replace(int index, int opens, boolean repeat) {
        CrateGuarantee old = crate.guarantees().get(index);
        crate.guarantees().set(index, new CrateGuarantee(Math.max(1, opens), repeat, old.item()));
        editor.crates().save();
        refresh();
    }

    @Override
    protected void onBottom(InventoryClickEvent event) {
        ItemStack item = event.getCurrentItem();
        if (item == null || item.isEmpty()) return;
        ItemStack chosen = item.clone();
        editor.prompts().ask(player, "Type which opening gives it, e.g. 10. Add repeat for every Nth opening: 10 repeat.", answer -> {
            String[] words = answer.trim().split("\\s+");
            try {
                int opens = Integer.parseInt(words[0]);
                if (opens < 1) throw new NumberFormatException();
                boolean repeat = words.length > 1 && words[1].equalsIgnoreCase("repeat");
                crate.guarantees().add(new CrateGuarantee(opens, repeat, chosen));
                editor.crates().save();
                page = Integer.MAX_VALUE;
            } catch (NumberFormatException e) {
                player.sendMessage(Component.text("That is not a number of openings (1 or more).", NamedTextColor.RED));
            }
            open();
        }, this::open);
    }
}
