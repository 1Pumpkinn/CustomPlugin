package net.rose.customplugin.feature.season;

import net.rose.customplugin.api.registry.WeaponRegistry;
import net.rose.customplugin.api.weapon.WeaponManager;
import net.rose.customplugin.feature.events.advent.AdventCalendar;
import net.rose.customplugin.feature.rank.Season1Rank;
import net.rose.customplugin.feature.team.TeamManager;
import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;
import org.bukkit.plugin.java.JavaPlugin;

/** What survives a season reset (docs/SEASONS.md), and the Season 1 rank that is the second reward of advent day 25. */
public final class SeasonModule implements PluginModule {

    private final WeaponManager weaponManager;
    private final WeaponRegistry weaponRegistry;
    private final TeamManager teamManager;
    private final AdventCalendar advent;
    private SeasonCarryover carryover;

    public SeasonModule(WeaponManager weaponManager, WeaponRegistry weaponRegistry, TeamManager teamManager,
                        AdventCalendar advent) {
        this.weaponManager = weaponManager;
        this.weaponRegistry = weaponRegistry;
        this.teamManager = teamManager;
        this.advent = advent;
    }

    @Override
    public void enable(ModuleRegistrar registrar) {
        JavaPlugin plugin = registrar.plugin();
        carryover = new SeasonCarryover(plugin, weaponManager, weaponRegistry, teamManager);
        registrar.listen(carryover);
        registrar.bindWithTab("season", new SeasonCommand(carryover));

        Season1Rank rank = new Season1Rank(plugin, carryover);
        rank.setupGroup();
        registrar.listen(rank);
        carryover.onSeasonStart(rank::restore);
        advent.addBonus(25, "Season 1 rank", rank::award);
    }

    @Override
    public void disable() {
        if (carryover != null) carryover.save();
    }
}
