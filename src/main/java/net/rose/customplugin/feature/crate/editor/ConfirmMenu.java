package net.rose.customplugin.feature.crate.editor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** "Are you sure?" with a green and a red button. */
final class ConfirmMenu extends Menu {

    private final String question;
    private final Runnable onConfirm;
    private final Runnable onCancel;

    ConfirmMenu(CrateEditor editor, Player player, String question, Runnable onConfirm, Runnable onCancel) {
        super(editor, player, 27, Component.text("Are you sure?", NamedTextColor.DARK_RED));
        this.question = question;
        this.onConfirm = onConfirm;
        this.onCancel = onCancel;
    }

    @Override
    protected void render() {
        fill(0, 27, filler());
        set(13, icon(Material.PAPER, question, NamedTextColor.YELLOW, line("This can't be undone.", NamedTextColor.GRAY)));
        set(11, icon(Material.LIME_CONCRETE, "Yes, do it", NamedTextColor.GREEN), e -> onConfirm.run());
        set(15, icon(Material.RED_CONCRETE, "No, go back", NamedTextColor.RED), e -> onCancel.run());
    }
}
