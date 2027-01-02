package net.rose.customplugin.feature.prestige;

import net.rose.customplugin.api.damage.DeathMessages;
import net.rose.customplugin.api.registry.WeaponRegistry;
import net.rose.customplugin.api.weapon.WeaponManager;
import net.rose.customplugin.command.RemoveWeaponCommand;
import net.rose.customplugin.feature.combat.CombatListener;
import net.rose.customplugin.feature.killeffect.KillEffects;
import net.rose.customplugin.feature.shop.ShopModule;
import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;
import net.rose.customplugin.weapon.killtoken.KillToken;

/** Prestige levels, their private vaults and token shop, and the 50/50 raffle. */
public final class PrestigeModule implements PluginModule {

    private final WeaponManager weaponManager;
    private final WeaponRegistry weaponRegistry;
    private final DeathMessages deathMessages;
    private final KillToken killToken;
    private final CombatListener combat;
    private final KillEffects killEffects;
    private final ShopModule shop;
    private final RemoveWeaponCommand removeWeapon;
    private PrestigeStore store;

    public PrestigeModule(WeaponManager weaponManager, WeaponRegistry weaponRegistry, DeathMessages deathMessages,
                          KillToken killToken, CombatListener combat, KillEffects killEffects, ShopModule shop,
                          RemoveWeaponCommand removeWeapon) {
        this.weaponManager = weaponManager;
        this.weaponRegistry = weaponRegistry;
        this.deathMessages = deathMessages;
        this.killToken = killToken;
        this.combat = combat;
        this.killEffects = killEffects;
        this.shop = shop;
        this.removeWeapon = removeWeapon;
    }

    @Override
    public void enable(ModuleRegistrar registrar) {
        store = new PrestigeStore(registrar.plugin());
        Prestige prestige = new Prestige(registrar.plugin(), store, weaponManager, shop::sellsWeapon);
        PrestigeTracker tracker = new PrestigeTracker(prestige, weaponRegistry, deathMessages);
        registrar.listen(tracker);
        weaponManager.lastUsed().onUse(tracker::used);
        killEffects.purchases(prestige);
        shop.weaponShop().discounts(prestige::discount);

        PrestigeMenu menu = new PrestigeMenu(prestige, killEffects, weaponRegistry);
        registrar.listen(menu);
        registrar.bindWithTab("prestige", menu);
        PrivateVaults vaults = new PrivateVaults(prestige, combat);
        registrar.listen(vaults);
        registrar.bind("pv", vaults);
        Raffle raffle = new Raffle(prestige, killToken);
        registrar.listen(raffle);
        registrar.bindWithTab("raffle", raffle);
        removeWeapon.addStorage(store::removeFromVaults);
    }

    @Override
    public void disable() {
        if (store != null) store.shutdown();
    }
}
