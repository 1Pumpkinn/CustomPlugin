package net.rose.customplugin.feature.chat;

import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;

/** Anti-slur: a slur in chat is a tempban (anti-slur in chat.yml) and the proof is saved to slur-evidence/. */
public final class ChatFilterModule implements PluginModule {

    @Override
    public void enable(ModuleRegistrar registrar) {
        registrar.listen(new SlurFilter(registrar.plugin()));
    }
}
