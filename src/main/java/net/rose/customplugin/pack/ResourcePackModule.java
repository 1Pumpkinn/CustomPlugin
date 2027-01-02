package net.rose.customplugin.pack;

import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;
import java.io.File;

/** The resource pack bundled in this jar, served by a built-in HTTP server (resource-pack in config.yml), and /weaponpack. */
public final class ResourcePackModule implements PluginModule {

    private final File jarFile;
    private ResourcePackManager manager;

    public ResourcePackModule(File jarFile) {
        this.jarFile = jarFile;
    }

    @Override
    public void enable(ModuleRegistrar registrar) {
        manager = new ResourcePackManager(registrar.plugin(), jarFile);
        manager.start();
        registrar.bindWithTab("weaponpack", new WeaponPackCommand(manager));
    }

    @Override
    public void disable() {
        if (manager != null) manager.stop();
    }
}
