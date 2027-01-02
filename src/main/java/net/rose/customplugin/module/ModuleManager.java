package net.rose.customplugin.module;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.logging.Level;

/** Enables modules in the order they are given, and disables them in the reverse order. */
public final class ModuleManager {

    private final ModuleRegistrar registrar;
    private final Deque<PluginModule> enabled = new ArrayDeque<>();

    public ModuleManager(ModuleRegistrar registrar) {
        this.registrar = registrar;
    }

    /** Enables the module and returns it, so that later modules can be given what it created. */
    public <T extends PluginModule> T enable(T module) {
        enabled.push(module); // before enabling, so a half-started module is still cleaned up
        module.enable(registrar);
        return module;
    }

    /** One module failing to stop doesn't keep the others from saving. */
    public void disableAll() {
        while (!enabled.isEmpty()) {
            PluginModule module = enabled.pop();
            try {
                module.disable();
            } catch (RuntimeException e) {
                registrar.plugin().getLogger().log(Level.SEVERE,
                        "Could not disable " + module.getClass().getSimpleName(), e);
            }
        }
    }
}
