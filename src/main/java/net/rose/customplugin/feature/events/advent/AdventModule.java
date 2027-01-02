package net.rose.customplugin.feature.events.advent;

import net.rose.customplugin.api.registry.WeaponRegistry;
import net.rose.customplugin.feature.shop.ShopCommandGuard;
import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;
import net.rose.customplugin.weapon.killtoken.KillToken;
import org.bukkit.plugin.java.JavaPlugin;

/** The advent calendar, opened by the gingerbread house NPC. */
public final class AdventModule implements PluginModule {

    private final KillToken killToken;
    private final PeppermintCandy peppermintCandy;
    private final WeaponRegistry weaponRegistry;
    private AdventCalendar calendar;

    public AdventModule(KillToken killToken, PeppermintCandy peppermintCandy, WeaponRegistry weaponRegistry) {
        this.killToken = killToken;
        this.peppermintCandy = peppermintCandy;
        this.weaponRegistry = weaponRegistry;
    }

    @Override
    public void enable(ModuleRegistrar registrar) {
        JavaPlugin plugin = registrar.plugin();
        calendar = new AdventCalendar(plugin);
        AdventRewards.register(calendar, killToken, peppermintCandy, weaponRegistry);

        AdventMenu menu = new AdventMenu(plugin, calendar);
        registrar.listen(menu);
        // The calendar is only opened by the gingerbread house NPC: /advent can't be typed, same as /shop.
        registrar.bind("advent", new AdventCommand(menu));
        registrar.listen(new ShopCommandGuard(plugin, "advent", "Visit the Gingerbread House to open the advent calendar."));

        AdventNpc npc = new AdventNpc(plugin, menu);
        registrar.listen(npc);
        registrar.bindWithTab("adventnpc", new AdventNpcCommand(npc, calendar));
    }

    /** The calendar, which other features add rewards to. Only set once the module is enabled. */
    public AdventCalendar calendar() {
        return calendar;
    }

    /** Makes sure the claims are on disk, so a restart never forgets which days were opened. */
    @Override
    public void disable() {
        if (calendar != null) calendar.save();
    }
}
