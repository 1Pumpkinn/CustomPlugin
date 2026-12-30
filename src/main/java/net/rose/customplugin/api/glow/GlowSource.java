package net.rose.customplugin.api.glow;

import net.kyori.adventure.text.format.NamedTextColor;

/** Glow colors per weapon. Later entries take priority. */
public enum GlowSource {

    SANTA_HAT(NamedTextColor.RED),
    HUNTERS_BOW(NamedTextColor.YELLOW),
    SIFT_SPEAR(NamedTextColor.AQUA);

    private final NamedTextColor color;

    GlowSource(NamedTextColor color) {
        this.color = color;
    }

    public NamedTextColor color() {
        return color;
    }
}
