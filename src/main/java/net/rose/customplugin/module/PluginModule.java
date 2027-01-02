package net.rose.customplugin.module;

/**
 * One self-contained part of the plugin: it creates its own objects, registers its own listeners and commands, and
 * cleans up after itself. Anything it needs from another part is passed to its constructor.
 */
public interface PluginModule {

    /** Sets the module up. Called once, from the plugin's onEnable. */
    void enable(ModuleRegistrar registrar);

    /** Saves and stops whatever the module has running. Also called if {@link #enable} failed part way. */
    default void disable() {
    }
}
