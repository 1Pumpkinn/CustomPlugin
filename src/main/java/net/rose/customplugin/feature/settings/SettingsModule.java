package net.rose.customplugin.feature.settings;

import net.rose.customplugin.api.cooldown.CooldownBars;
import net.rose.customplugin.feature.combat.CombatListener;
import net.rose.customplugin.feature.spawn.SpawnZone;
import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;

/** /settings: per-player options, including Anon Mode. */
public final class SettingsModule implements PluginModule {

    private final SpawnZone spawnZone;
    private final CooldownBars cooldownBars;
    private final CombatListener combat;
    private SafeZoneVisibility safeZoneVisibility;
    private AnonMode anonMode;

    public SettingsModule(SpawnZone spawnZone, CooldownBars cooldownBars, CombatListener combat) {
        this.spawnZone = spawnZone;
        this.cooldownBars = cooldownBars;
        this.combat = combat;
    }

    @Override
    public void enable(ModuleRegistrar registrar) {
        PlayerSettings settings = new PlayerSettings(registrar.plugin());
        safeZoneVisibility = new SafeZoneVisibility(registrar.plugin(), spawnZone, settings);
        registrar.listen(safeZoneVisibility);
        anonMode = new AnonMode(registrar.plugin(), settings);
        registrar.listen(anonMode);
        SettingsMenu menu = new SettingsMenu(settings, cooldownBars, safeZoneVisibility, anonMode, combat);
        registrar.listen(menu);
        registrar.bind("settings", menu);
    }

    /** Used by the nametags, which have to follow who is disguised. Only set once the module is enabled. */
    public AnonMode anonMode() {
        return anonMode;
    }

    @Override
    public void disable() {
        if (safeZoneVisibility != null) safeZoneVisibility.shutdown();
        if (anonMode != null) anonMode.shutdown();
    }
}
