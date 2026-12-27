package net.rose.customplugin.feature.crate.editor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.feature.crate.Crate;
import net.rose.customplugin.feature.crate.animation.CrateAnimation;
import net.rose.customplugin.feature.crate.animation.CrateAnimations;
import net.rose.customplugin.util.ColorText;
import net.rose.customplugin.util.WeaponRewards;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.ArrayList;
import java.util.List;

/** The settings of one crate. */
final class CrateMenu extends Menu {

    private final Crate crate;

    CrateMenu(CrateEditor editor, Player player, Crate crate) {
        super(editor, player, 27, Component.text("Edit ", NamedTextColor.DARK_GRAY).append(ColorText.parse(crate.name())));
        this.crate = crate;
    }

    @Override
    protected void render() {
        fill(0, 27, filler());

        set(10, icon(Material.NAME_TAG, "Crate name", NamedTextColor.GOLD,
                        ColorText.parse(crate.name()),
                        Component.empty(),
                        line("Click to change (color codes work)", NamedTextColor.YELLOW)),
                e -> promptName(false));

        set(11, icon(Material.TRIPWIRE_HOOK, "Key name", NamedTextColor.GOLD,
                        ColorText.parse(crate.keyName()),
                        Component.empty(),
                        line(crate.hasCustomKeyName() ? "Custom name" : "Auto: the crate's name and colors", NamedTextColor.GRAY),
                        line("Click to change (color codes work, 'auto' resets)", NamedTextColor.YELLOW)),
                e -> promptName(true));

        set(12, animationIcon(), this::cycleAnimation);

        set(13, hologramIcon(), e -> {
            if (e.isRightClick()) {
                crate.setHologram(crate.hologram().isEmpty() ? Crate.DEFAULT_HOLOGRAM : List.of());
                editor.crates().changed(crate);
                refresh();
            } else {
                promptHologram();
            }
        });

        set(14, icon(Material.CHEST, line("Rewards (" + crate.rewards().size() + ")", NamedTextColor.GOLD), List.of(
                line("Add, remove and set the chance of rewards", NamedTextColor.GRAY),
                Component.empty(), line("Click to open", NamedTextColor.YELLOW))),
                e -> new RewardsMenu(editor, player, crate, 0).open());

        set(15, icon(Material.BOOK, line("Guaranteed rewards (" + crate.guarantees().size() + ")", NamedTextColor.GOLD), List.of(
                line("Prizes given on a player's Nth opening", NamedTextColor.GRAY),
                Component.empty(), line("Click to open", NamedTextColor.YELLOW))),
                e -> new GuaranteesMenu(editor, player, crate, 0).open());

        set(16, icon(Material.ENDER_EYE, "Preview", NamedTextColor.GOLD,
                line("See it the way players do", NamedTextColor.GRAY)),
                e -> editor.opener().preview(player, crate));

        set(19, icon(Material.TRIPWIRE_HOOK, line("Get a key", NamedTextColor.GREEN), List.of(
                line("Left-click: 1 key", NamedTextColor.GRAY), line("Shift-click: 64 keys", NamedTextColor.GRAY))),
                e -> {
                    WeaponRewards.give(player, List.of(editor.crates().createKey(crate, e.isShiftClick() ? 64 : 1)));
                    player.sendMessage(Component.text("You received a key.", NamedTextColor.GREEN));
                });

        set(20, icon(Material.GRASS_BLOCK, line("Crate blocks (" + crate.blocks().size() + ")", NamedTextColor.GREEN), List.of(
                line("Look at a block, then:", NamedTextColor.GRAY),
                line("Left-click: make it open this crate", NamedTextColor.GRAY),
                line("Right-click: stop it opening a crate", NamedTextColor.GRAY))),
                this::blockClick);

        set(22, icon(Material.ARROW, "Back", NamedTextColor.YELLOW), e -> new CrateListMenu(editor, player, 0).open());

        set(25, icon(Material.RED_CONCRETE, line("Delete crate", NamedTextColor.RED), List.of(
                line("Removes " + crate.id() + ", its rewards and its blocks", NamedTextColor.GRAY))),
                e -> new ConfirmMenu(editor, player, "Delete crate " + crate.id() + "?", () -> {
                    editor.crates().delete(crate.id());
                    player.sendMessage(Component.text("Deleted crate " + crate.id() + ".", NamedTextColor.GREEN));
                    new CrateListMenu(editor, player, 0).open();
                }, this::open).open());
    }

    private org.bukkit.inventory.ItemStack animationIcon() {
        List<Component> lore = new ArrayList<>();
        for (CrateAnimation animation : CrateAnimations.all()) {
            boolean current = animation.id().equals(crate.animation());
            lore.add(line((current ? "> " : "  ") + animation.id() + " - " + animation.description(),
                    current ? NamedTextColor.GREEN : NamedTextColor.GRAY));
        }
        lore.add(Component.empty());
        lore.add(line("Left-click: next, right-click: previous", NamedTextColor.YELLOW));
        return icon(Material.NETHER_STAR, line("Opening animation", NamedTextColor.GOLD), lore);
    }

    private void cycleAnimation(InventoryClickEvent event) {
        List<CrateAnimation> all = new ArrayList<>(CrateAnimations.all());
        int index = 0;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id().equals(crate.animation())) index = i;
        }
        index = (index + (event.isRightClick() ? all.size() - 1 : 1)) % all.size();
        crate.setAnimation(all.get(index).id());
        editor.crates().save();
        refresh();
    }

    private org.bukkit.inventory.ItemStack hologramIcon() {
        List<Component> lore = new ArrayList<>();
        if (crate.hologram().isEmpty()) lore.add(line("Off", NamedTextColor.RED));
        for (String text : crate.hologram()) lore.add(ColorText.parse(text));
        lore.add(Component.empty());
        lore.add(line("Left-click: type new lines (use | between lines)", NamedTextColor.YELLOW));
        lore.add(line("Right-click: turn on/off", NamedTextColor.YELLOW));
        lore.add(line("{name} {key} {rewards} are filled in", NamedTextColor.DARK_GRAY));
        return icon(Material.OAK_SIGN, line("Hologram", NamedTextColor.GOLD), lore);
    }

    private void promptName(boolean key) {
        editor.prompts().ask(player, "Type the new " + (key ? "key" : "crate") + " name. Color codes work, e.g. &6&lMy Crate or &#CD7F32Bronze." + (key ? " Type auto to copy the crate's name and colors." : ""),
                answer -> {
                    if (key) crate.setKeyName(answer);
                    else crate.setName(answer);
                    editor.crates().changed(crate);
                    open();
                }, this::open);
    }

    private void promptHologram() {
        editor.prompts().ask(player, "Type the hologram lines, separated by | (or off, or default). Example: {name} | &7Right-click with a key",
                answer -> {
                    if (answer.equalsIgnoreCase("off")) {
                        crate.setHologram(List.of());
                    } else if (answer.equalsIgnoreCase("default")) {
                        crate.setHologram(Crate.DEFAULT_HOLOGRAM);
                    } else {
                        List<String> lines = new ArrayList<>();
                        for (String line : answer.split("\\|")) {
                            if (!line.isBlank()) lines.add(line.trim());
                        }
                        if (lines.isEmpty()) {
                            open();
                            return;
                        }
                        crate.setHologram(lines);
                    }
                    editor.crates().changed(crate);
                    open();
                }, this::open);
    }

    private void blockClick(InventoryClickEvent event) {
        Block block = player.getTargetBlockExact(6);
        if (block == null || block.getType() == Material.AIR) {
            player.sendMessage(Component.text("Look at a block (up to 6 blocks away) first.", NamedTextColor.RED));
            return;
        }
        if (event.isRightClick()) {
            Crate was = editor.crates().unbind(block);
            player.sendMessage(was == null ? Component.text("That block is not a crate.", NamedTextColor.RED)
                    : Component.text("That block no longer opens " + was.id() + ".", NamedTextColor.GREEN));
        } else {
            editor.crates().bind(crate, block);
            player.sendMessage(Component.text("That block now opens ", NamedTextColor.GREEN).append(ColorText.parse(crate.name()))
                    .append(Component.text(".", NamedTextColor.GREEN)));
        }
        refresh();
    }
}
