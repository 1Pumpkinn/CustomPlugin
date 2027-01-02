package net.rose.customplugin.feature.contracts;

import net.rose.customplugin.api.weapon.WeaponManager;
import net.rose.customplugin.feature.shop.ShopCommandGuard;
import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;
import net.rose.customplugin.util.WeaponRewards;
import net.rose.customplugin.weapon.killtoken.KillToken;
import net.rose.customplugin.weapon.turtlearmor.TurtleArmor;
import org.bukkit.plugin.java.JavaPlugin;

/** Daily contracts, opened by the Contracts NPC. */
public final class ContractModule implements PluginModule {

    private final WeaponRewards weaponRewards;
    private final KillToken killToken;
    private final TurtleArmor turtleArmor;
    private final WeaponManager weaponManager;
    private ContractManager contracts;

    public ContractModule(WeaponRewards weaponRewards, KillToken killToken, TurtleArmor turtleArmor,
                          WeaponManager weaponManager) {
        this.weaponRewards = weaponRewards;
        this.killToken = killToken;
        this.turtleArmor = turtleArmor;
        this.weaponManager = weaponManager;
    }

    @Override
    public void enable(ModuleRegistrar registrar) {
        JavaPlugin plugin = registrar.plugin();
        contracts = new ContractManager(plugin, weaponRewards, killToken, turtleArmor);
        contracts.start();
        registrar.listen(new ContractListener(plugin, contracts, weaponManager));
        ContractMenu menu = new ContractMenu(plugin, contracts);
        registrar.listen(menu);
        registrar.bind("contracts", new ContractCommand(menu));
        registrar.listen(new ShopCommandGuard(plugin, "contracts", "Talk to the Contracts NPC to open your daily contracts."));
        registrar.bindWithTab("contractadmin", new ContractAdminCommand(contracts));
    }

    @Override
    public void disable() {
        if (contracts != null) contracts.shutdown();
    }
}
