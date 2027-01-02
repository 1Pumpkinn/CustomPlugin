package net.rose.customplugin.command;

import net.rose.customplugin.api.registry.Customs;
import net.rose.customplugin.api.registry.DisabledWeapons;
import net.rose.customplugin.api.registry.WeaponRegistry;
import net.rose.customplugin.api.weapon.WeaponManager;
import net.rose.customplugin.feature.events.advent.PeppermintCandy;
import net.rose.customplugin.listener.WeaponLoreRefresher;
import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;
import net.rose.customplugin.weapon.killtoken.KillToken;
import net.rose.customplugin.feature.forge.ForgeModule;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.Map;

/** /customplugin reload, /weapon, /customweapon, /testdummy and the enchant command, plus keeping existing weapons up to date. */
public final class WeaponAdminModule implements PluginModule {

    private final WeaponRegistry weaponRegistry;
    private final Customs customs;
    private final WeaponManager weaponManager;
    private final DisabledWeapons disabledWeapons;
    private final ForgeModule forge;
    private final KillToken killToken;
    private final PeppermintCandy peppermintCandy;

    public WeaponAdminModule(WeaponRegistry weaponRegistry, Customs customs, WeaponManager weaponManager,
                             DisabledWeapons disabledWeapons, ForgeModule forge, KillToken killToken,
                             PeppermintCandy peppermintCandy) {
        this.weaponRegistry = weaponRegistry;
        this.customs = customs;
        this.weaponManager = weaponManager;
        this.disabledWeapons = disabledWeapons;
        this.forge = forge;
        this.killToken = killToken;
        this.peppermintCandy = peppermintCandy;
    }

    @Override
    public void enable(ModuleRegistrar registrar) {
        JavaPlugin plugin = registrar.plugin();
        // Weapons keep the lore, damage and so on they were created with, so existing ones are brought up to date when
        // their owner joins, they are picked up or their chest is opened, and all at once on /customplugin reload.
        WeaponLoreRefresher loreRefresher = new WeaponLoreRefresher(plugin, weaponRegistry, customs, weaponManager,
                forge.storage());
        registrar.listen(loreRefresher);
        registrar.bindWithTab("customplugin",
                new ReloadCommand(plugin, weaponManager::installConfigDefaults, loreRefresher::refreshAll));
        registrar.bindWithTab("weapon", new WeaponCommand(weaponRegistry,
                Map.of("killtoken", killToken::create, "peppermintcandy", peppermintCandy::create)));
        registrar.bindWithTab("customweapon", new CustomWeaponCommand(weaponRegistry, disabledWeapons));
        registrar.listen(new WeaponEnchantCommand(customs));
        TestDummyCommand testDummy = new TestDummyCommand(plugin, weaponRegistry, forge.registry(), forge.storage());
        registrar.listen(testDummy);
        registrar.bindWithTab("testdummy", testDummy);
    }
}
