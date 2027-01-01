package net.rose.customplugin.api.enchant;

import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;

/** Rarity of a forge enchant. Weights are percentages and add up to 100. */
public enum EnchantRarity {

    LEGENDARY("Legendary", 1, NamedTextColor.GOLD),
    EPIC("Epic", 11, NamedTextColor.LIGHT_PURPLE),
    RARE("Rare", 21, NamedTextColor.AQUA),
    COMMON("Common", 65, NamedTextColor.GRAY),
    CURSE("Curse", 2, NamedTextColor.RED);

    private final String displayName;
    private final int weight;
    private final TextColor color;

    EnchantRarity(String displayName, int weight, TextColor color) {
        this.displayName = displayName;
        this.weight = weight;
        this.color = color;
    }

    public String displayName() {
        return displayName;
    }

    public int weight() {
        return weight;
    }

    public TextColor color() {
        return color;
    }
}
