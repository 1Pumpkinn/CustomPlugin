package net.rose.customplugin.feature.nocollision;

import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;

/** No player collision inside chosen WorldGuard regions (/nocollision). */
public final class NoCollisionModule implements PluginModule {

    private NoCollision noCollision;

    @Override
    public void enable(ModuleRegistrar registrar) {
        noCollision = new NoCollision(registrar.plugin());
        registrar.listen(noCollision);
        noCollision.start();
        registrar.bindWithTab("nocollision", new NoCollisionCommand(noCollision));
    }

    @Override
    public void disable() {
        if (noCollision != null) noCollision.shutdown();
    }
}
