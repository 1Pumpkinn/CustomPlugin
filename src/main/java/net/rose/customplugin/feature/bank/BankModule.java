package net.rose.customplugin.feature.bank;

import net.rose.customplugin.feature.combat.CombatListener;
import net.rose.customplugin.feature.shop.ShopCommandGuard;
import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;
import net.rose.customplugin.weapon.killtoken.KillToken;

/** Stored kill tokens. Opened by an NPC: /bank can't be typed. */
public final class BankModule implements PluginModule {

    private final KillToken killToken;
    private final CombatListener combat;

    public BankModule(KillToken killToken, CombatListener combat) {
        this.killToken = killToken;
        this.combat = combat;
    }

    @Override
    public void enable(ModuleRegistrar registrar) {
        BankMenu menu = new BankMenu(registrar.plugin(), new Bank(registrar.plugin(), killToken), combat);
        registrar.listen(menu);
        registrar.bind("bank", new BankCommand(menu));
        registrar.listen(new ShopCommandGuard(registrar.plugin(), "bank", "Talk to the Banker NPC to open your bank."));
    }
}
