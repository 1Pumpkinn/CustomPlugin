package net.rose.customplugin.feature.crate.animation;

/**
 * One way of showing a crate opening, either a {@link GuiAnimation} (a screen) or a {@link DisplayAnimation} (items
 * floating above the crate). The prize is already decided; an animation only decides how it is shown. Add new ones in
 * {@link CrateAnimations}.
 */
public sealed interface CrateAnimation permits GuiAnimation, DisplayAnimation {

    /** Lower-case name used in /crate setanimation and crates.yml. */
    String id();

    String description();
}
