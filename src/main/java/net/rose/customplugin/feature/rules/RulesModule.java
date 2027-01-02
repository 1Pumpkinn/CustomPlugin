package net.rose.customplugin.feature.rules;

import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;

/** The rules dialog on first join, /rules and its in-game editor (rules.yml). */
public final class RulesModule implements PluginModule {

    @Override
    public void enable(ModuleRegistrar registrar) {
        RulesStore store = new RulesStore(registrar.plugin());
        RulesDialogs dialogs = new RulesDialogs(store);
        RulesListener listener = new RulesListener(registrar.plugin(), store, dialogs);
        registrar.listen(listener);
        registrar.bindWithTab("rules", new RulesCommand(registrar.plugin(), store, dialogs, listener));
    }
}
