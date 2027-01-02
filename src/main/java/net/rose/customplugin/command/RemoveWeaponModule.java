package net.rose.customplugin.command;

import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponManager;
import net.rose.customplugin.feature.events.advent.PeppermintCandy;
import net.rose.customplugin.feature.events.advent.PeppermintCandyListener;
import net.rose.customplugin.feature.team.TeamManager;
import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;

/** /removeweapon <item> <player|all>: every weapon and armor piece, plus the candy. */
public final class RemoveWeaponModule implements PluginModule {

    private final WeaponManager weaponManager;
    private final PeppermintCandy peppermintCandy;
    private final TeamManager teamManager;
    private RemoveWeaponCommand command;

    public RemoveWeaponModule(WeaponManager weaponManager, PeppermintCandy peppermintCandy, TeamManager teamManager) {
        this.weaponManager = weaponManager;
        this.peppermintCandy = peppermintCandy;
        this.teamManager = teamManager;
    }

    @Override
    public void enable(ModuleRegistrar registrar) {
        registrar.listen(new PeppermintCandyListener(peppermintCandy));

        command = new RemoveWeaponCommand(registrar.plugin());
        for (CustomWeapon weapon : weaponManager.all()) command.addMatcher(weapon.id(), weapon::isWeapon);
        command.addMatcher("peppermintcandy", peppermintCandy::isCandy);
        command.addStorage(teamManager::removeFromVaults);
        registrar.listen(command);
        registrar.bindWithTab("removeweapon", command);
    }

    /** The command, so other features can add their storage to it. Only set once the module is enabled. */
    public RemoveWeaponCommand command() {
        return command;
    }
}
