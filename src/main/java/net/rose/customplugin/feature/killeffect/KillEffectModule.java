package net.rose.customplugin.feature.killeffect;

import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;
import org.bukkit.plugin.java.JavaPlugin;

/** Kill effects: played where a player dies to another player, for killers with the effect's permission. */
public final class KillEffectModule implements PluginModule {

    private KillEffects effects;

    @Override
    public void enable(ModuleRegistrar registrar) {
        JavaPlugin plugin = registrar.plugin();
        effects = new KillEffects(plugin);
        registerEffects(plugin);
        registrar.listen(effects);
        KillEffectMenu menu = new KillEffectMenu(plugin, effects);
        registrar.listen(menu);
        registrar.bindWithTab("killeffect", new KillEffectCommand(effects, menu));
    }

    /** Add new kill effects here. */
    private void registerEffects(JavaPlugin plugin) {
        effects.register(new SnowmanEffect(plugin));
        effects.register(new SoulEffect(plugin));
        effects.register(new SmiteEffect(plugin));
        effects.register(new GravestoneEffect(plugin));
        effects.register(new BlackHoleEffect(plugin));
        effects.register(new FireworksEffect(plugin));
        effects.register(new JackpotEffect(plugin));
        effects.register(new SwordsEffect(plugin));
        effects.register(new ChickensEffect(plugin));
    }

    /** The registry of effects, which prestige adds its purchases to. Only set once the module is enabled. */
    public KillEffects effects() {
        return effects;
    }

    @Override
    public void disable() {
        if (effects != null) effects.shutdown();
    }
}
