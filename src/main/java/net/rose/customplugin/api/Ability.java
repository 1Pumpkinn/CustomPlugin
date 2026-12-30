package net.rose.customplugin.api;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

/** One lore line: a trigger ("Offhand", "Passive"...) and a description. */
public record Ability(String trigger, String description) {

    /** Passive lines are listed last. */
    public static final String PASSIVE = "Passive";

    public static Ability of(String trigger, String description) {
        return new Ability(trigger, description);
    }

    /** Offhand key (F). */
    public static Ability offhand(String description) {
        return new Ability("Offhand", description);
    }

    /** Always on. */
    public static Ability passive(String description) {
        return new Ability(PASSIVE, description);
    }

    /** Right-click. */
    public static Ability use(String description) {
        return new Ability("Use", description);
    }

    public Component toLore(TextColor color) {
        return Component.text(trigger, color)
                .append(Component.text(" - " + description, NamedTextColor.GRAY))
                .decoration(TextDecoration.ITALIC, false);
    }
}
