package net.rose.customplugin.feature.rules;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.TextDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.util.ColorText;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.List;
import java.util.function.BiConsumer;

/** Builds the rules dialog and its in-game editor. */
public final class RulesDialogs {

    public static final String ADMIN_PERMISSION = "customplugin.rules.admin";

    private static final int BODY_WIDTH = 310;
    private static final int TITLE_LENGTH = 100;
    private static final int BUTTON_LENGTH = 40;
    private static final String HEADER_STYLE = "&6&l&n";
    /** Keeps the saved response well inside the client's packet limit. */
    private static final int BODY_LENGTH = 8000;

    private final RulesStore store;

    public RulesDialogs(RulesStore store) {
        this.store = store;
    }

    /**
     * The first-join dialog. The Agree button is an action button, not a footer button, so it sits under the text and
     * a player has to scroll down to reach it. Escape doesn't close it.
     */
    public void showAgreement(Player player, Runnable onAgree) {
        showWithButton(player, store.rules(), button(store.rules().agreeButton(), 200, (view, clicker) -> onAgree.run()));
    }

    /** /rules for someone who already agreed: read only. */
    public void showRules(Player player) {
        RulesStore.Rules rules = store.rules();
        DialogBase base = base(rules, true);
        ActionButton close = ActionButton.builder(Component.text("Accept")).width(200).build();
        player.showDialog(Dialog.create(builder -> builder.empty().base(base).type(DialogType.notice(close))));
    }

    public void openEditor(Player player) {
        openEditor(player, store.rules());
    }

    private void openEditor(Player player, RulesStore.Rules draft) {
        List<DialogInput> inputs = List.of(
                DialogInput.text("title", Component.text("Title"))
                        .width(BODY_WIDTH)
                        .maxLength(Math.max(TITLE_LENGTH, draft.title().length()))
                        .initial(draft.title())
                        .build(),
                DialogInput.text("body", Component.text("Rules (start a line with # for a header, & for colours)"))
                        .width(BODY_WIDTH)
                        .maxLength(Math.max(BODY_LENGTH, draft.body().length()))
                        .initial(draft.body())
                        .multiline(TextDialogInput.MultilineOptions.create(null, 130))
                        .build(),
                DialogInput.text("agree", Component.text("Agree button text"))
                        .width(BODY_WIDTH)
                        .maxLength(Math.max(BUTTON_LENGTH, draft.agreeButton().length()))
                        .initial(draft.agreeButton())
                        .build());

        DialogBase base = DialogBase.builder(Component.text("Rules Editor"))
                .canCloseWithEscape(true)
                .pause(false)
                .inputs(inputs)
                .build();

        List<ActionButton> buttons = List.of(
                button("&aSave", 100, (view, clicker) -> save(clicker, read(view, draft))),
                button("&ePreview", 100, (view, clicker) -> preview(clicker, read(view, draft))),
                button("&cCancel", 100, (view, clicker) -> { }));

        player.showDialog(Dialog.create(builder -> builder.empty()
                .base(base)
                .type(DialogType.multiAction(buttons).columns(3).build())));
    }

    private void preview(Player player, RulesStore.Rules draft) {
        showWithButton(player, draft, button("&eBack to editor", 200, (view, clicker) -> {
            if (clicker.hasPermission(ADMIN_PERMISSION)) openEditor(clicker, draft);
        }));
    }

    private void save(Player player, RulesStore.Rules draft) {
        if (!player.hasPermission(ADMIN_PERMISSION)) return;
        if (draft.title().isBlank() || draft.body().isBlank() || draft.agreeButton().isBlank()) {
            player.sendMessage(Component.text("Nothing saved: no field can be empty.", NamedTextColor.RED));
            openEditor(player, draft);
            return;
        }
        store.save(draft);
        player.sendMessage(Component.text("Rules saved. Use /rules reset all to make everyone agree again.",
                NamedTextColor.GREEN));
    }

    private static RulesStore.Rules read(DialogResponseView view, RulesStore.Rules fallback) {
        String title = view.getText("title");
        String body = view.getText("body");
        String agree = view.getText("agree");
        return new RulesStore.Rules(
                title == null ? fallback.title() : title,
                body == null ? fallback.body() : body.replace("\r", ""),
                agree == null ? fallback.agreeButton() : agree);
    }

    private void showWithButton(Player player, RulesStore.Rules rules, ActionButton button) {
        DialogBase base = base(rules, false);
        player.showDialog(Dialog.create(builder -> builder.empty()
                .base(base)
                .type(DialogType.multiAction(List.of(button)).columns(1).build())));
    }

    private static DialogBase base(RulesStore.Rules rules, boolean escapable) {
        return DialogBase.builder(ColorText.parse(rules.title()))
                .canCloseWithEscape(escapable)
                .pause(false)
                .body(List.of(DialogBody.plainMessage(format(rules.body()), BODY_WIDTH)))
                .build();
    }

    /** Each line on its own, so a header's style never runs into the rules under it. */
    private static Component format(String body) {
        return Component.join(JoinConfiguration.newlines(), body.lines().map(RulesDialogs::formatLine).toList());
    }

    /** "# Combat" is a header; its own colour codes (e.g. "# &c&lCombat") replace the default style. */
    private static Component formatLine(String line) {
        if (!line.startsWith("#")) return ColorText.parse(line);
        return ColorText.parse(HEADER_STYLE + line.substring(1).strip());
    }

    private static ActionButton button(String label, int width, BiConsumer<DialogResponseView, Player> onClick) {
        DialogAction action = DialogAction.customClick((view, audience) -> {
            if (audience instanceof Player player && player.isOnline()) onClick.accept(view, player);
        }, ClickCallback.Options.builder().uses(1).lifetime(Duration.ofHours(24)).build());
        return ActionButton.builder(ColorText.parse(label)).width(width).action(action).build();
    }
}
