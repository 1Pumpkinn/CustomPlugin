package net.rose.customplugin.feature.crate.editor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.feature.crate.Crate;
import net.rose.customplugin.feature.crate.CrateManager;
import net.rose.customplugin.util.ColorText;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Every crate, paged. Click one to edit it; the star makes a new crate. */
final class CrateListMenu extends Menu {

    private static final int PAGE_SIZE = 45;

    private int page;

    CrateListMenu(CrateEditor editor, Player player, int page) {
        super(editor, player, 54, Component.text("Crates", NamedTextColor.DARK_GRAY));
        this.page = page;
    }

    @Override
    protected void render() {
        List<Crate> all = new ArrayList<>(editor.crates().all());
        int pages = Math.max(1, (all.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        page = Math.max(0, Math.min(page, pages - 1));

        for (int slot = 0; slot < PAGE_SIZE; slot++) {
            int index = page * PAGE_SIZE + slot;
            if (index >= all.size()) break;
            Crate crate = all.get(index);
            set(slot, icon(Material.CHEST, ColorText.parse(crate.name()), List.of(
                    line("Id: " + crate.id(), NamedTextColor.DARK_GRAY),
                    line(crate.rewards().size() + " rewards, " + crate.guarantees().size() + " guarantees", NamedTextColor.GRAY),
                    line(crate.blocks().size() + " blocks, animation: " + crate.animation(), NamedTextColor.GRAY),
                    Component.empty(),
                    line("Click to edit", NamedTextColor.YELLOW))),
                    e -> new CrateMenu(editor, player, crate).open());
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
        set(49, icon(Material.NETHER_STAR, "New crate", NamedTextColor.GREEN,
                line("Click, then type an id in chat", NamedTextColor.GRAY)), e -> create());
        set(48, icon(Material.BARRIER, "Close", NamedTextColor.RED), e -> player.closeInventory());
        set(50, icon(Material.FISHING_ROD, "Fishing loot", NamedTextColor.AQUA,
                line("What fishing gives: fish, kill tokens, keys...", NamedTextColor.GRAY),
                line("Click to edit the table", NamedTextColor.YELLOW)), e -> editor.openFishing(player));
    }

    private void create() {
        editor.prompts().ask(player, "Type an id for the new crate (letters, numbers, - and _, up to 32).", answer -> {
            String id = answer.toLowerCase(Locale.ROOT);
            if (!CrateManager.validId(id)) {
                player.sendMessage(Component.text("That id can only have letters, numbers, - and _ (up to 32).", NamedTextColor.RED));
                open();
                return;
            }
            Crate crate = editor.crates().create(id);
            if (crate == null) {
                player.sendMessage(Component.text("There is already a crate called " + id + ".", NamedTextColor.RED));
                open();
                return;
            }
            new CrateMenu(editor, player, crate).open();
        }, this::open);
    }
}
