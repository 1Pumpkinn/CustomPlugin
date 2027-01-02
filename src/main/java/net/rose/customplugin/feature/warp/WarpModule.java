package net.rose.customplugin.feature.warp;

import net.rose.customplugin.feature.combat.CombatListener;
import net.rose.customplugin.feature.shop.ShopCommandGuard;
import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;
import java.util.Set;

/** Warps: /warp <name>, run by an NPC, teleports after a countdown (warp.delay-seconds in teams.yml) during which you can't move. */
public final class WarpModule implements PluginModule {

    private final CombatListener combat;
    private WarpManager manager;

    public WarpModule(CombatListener combat) {
        this.combat = combat;
    }

    @Override
    public void enable(ModuleRegistrar registrar) {
        manager = new WarpManager(registrar.plugin(), combat);
        registrar.listen(new WarpListener(manager));
        registrar.bindWithTab("warp", new WarpCommand(manager));
        registrar.listen(new ShopCommandGuard(registrar.plugin(), "warp", "Talk to a Warp NPC to warp.",
                "customplugin.warp.admin", Set.of("set", "delete", "remove", "del", "list")));
    }

    /** The warp countdown, which team warps use too. Only set once the module is enabled. */
    public WarpManager manager() {
        return manager;
    }

    @Override
    public void disable() {
        if (manager != null) manager.shutdown();
    }
}
