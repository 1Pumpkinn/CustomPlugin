package net.rose.customplugin.feature.rank;

import net.rose.customplugin.feature.settings.AnonMode;
import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;

/** Gradient nametags above players' heads. */
public final class NametagModule implements PluginModule {

    private final AnonMode anonMode;
    private GradientNametags nametags;

    public NametagModule(AnonMode anonMode) {
        this.anonMode = anonMode;
    }

    @Override
    public void enable(ModuleRegistrar registrar) {
        nametags = new GradientNametags(registrar.plugin(), anonMode);
        registrar.listen(nametags);
        nametags.start();
    }

    @Override
    public void disable() {
        if (nametags != null) nametags.shutdown();
    }
}
