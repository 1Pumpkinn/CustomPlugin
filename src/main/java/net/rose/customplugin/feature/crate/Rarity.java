package net.rose.customplugin.feature.crate;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * How rare a crate reward is. A reward can have one set by hand (/crate setrarity, or F in the rewards editor); one
 * with none set ("auto") gets it from its chance in the crate, see {@link #fromChance(double)}.
 */
public enum Rarity {
    COMMON("Common", NamedTextColor.GRAY),
    UNCOMMON("Uncommon", NamedTextColor.GREEN),
    RARE("Rare", NamedTextColor.AQUA),
    EPIC("Epic", NamedTextColor.LIGHT_PURPLE),
    LEGENDARY("Legendary", NamedTextColor.GOLD);

    private final String label;
    private final NamedTextColor color;

    Rarity(String label, NamedTextColor color) {
        this.label = label;
        this.color = color;
    }

    public String label() {
        return label;
    }

    public NamedTextColor color() {
        return color;
    }

    /** The rarity of a reward that has none set, from its chance in percent: under 1 legendary, 5 epic, 15 rare, 35 uncommon. */
    public static Rarity fromChance(double percent) {
        if (percent < 1.0) return LEGENDARY;
        if (percent < 5.0) return EPIC;
        if (percent < 15.0) return RARE;
        if (percent < 35.0) return UNCOMMON;
        return COMMON;
    }

    /** The rarity called this (case does not matter), or null for "auto", "none" and anything unknown. */
    public static Rarity parse(String text) {
        if (text == null) return null;
        try {
            return valueOf(text.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Whether the text is a rarity or one of the words for "auto". */
    public static boolean isRarityOrAuto(String text) {
        return parse(text) != null || (text != null && (text.equalsIgnoreCase("auto") || text.equalsIgnoreCase("none")));
    }

    /** The next one when cycling: auto (null), common, ... legendary, then auto again. */
    public static Rarity cycle(Rarity current) {
        if (current == null) return COMMON;
        Rarity[] all = values();
        return current.ordinal() + 1 < all.length ? all[current.ordinal() + 1] : null;
    }

    /** "Rarity: Epic" in the rarity's color. */
    public Component line() {
        return Component.text("Rarity: ", NamedTextColor.GRAY)
                .append(Component.text(label, color, TextDecoration.BOLD))
                .decoration(TextDecoration.ITALIC, false);
    }

    /** The label in the rarity's color, for messages. */
    public Component tag() {
        return Component.text(label, color);
    }

    /** A copy of the item with a rarity line at the end of its lore. Only for showing; never what a player is handed. */
    public ItemStack mark(ItemStack item) {
        ItemStack copy = item.clone();
        ItemMeta meta = copy.getItemMeta();
        if (meta == null) return copy;
        List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
        lore.add(Component.empty());
        lore.add(line());
        meta.lore(lore);
        copy.setItemMeta(meta);
        return copy;
    }
}
