package net.rose.customplugin.feature.leaderboard;

import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;

/** Floating leaderboard menu (kills / playtime / deaths / fishing, paged, one view per player). */
public final class LeaderboardModule implements PluginModule {

    private LeaderboardManager manager;

    @Override
    public void enable(ModuleRegistrar registrar) {
        manager = new LeaderboardManager(registrar.plugin());
        registrar.listen(manager);
        manager.start();
        registrar.bindWithTab("leaderboard", new LeaderboardCommand(manager));
    }

    @Override
    public void disable() {
        if (manager != null) manager.shutdown();
    }
}
