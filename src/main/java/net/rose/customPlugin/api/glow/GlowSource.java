package net.rose.customPlugin.api.glow;

import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Every weapon that makes entities glow, and the color its glow always has. The color belongs to the weapon, so
 * nothing else on the server (a rank plugin's team colors, for example) decides what a weapon's glow looks like.
 *
 * <p>The order is the priority: when two weapons light the same entity at once, the one declared later wins.
 */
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
