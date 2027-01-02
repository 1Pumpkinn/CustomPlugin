package net.rose.customplugin.feature.bounty;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.feature.combat.CombatListener;
import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;
import net.rose.customplugin.weapon.killtoken.KillToken;
import org.bukkit.plugin.java.JavaPlugin;

/** Bounties on players, the bounty board NPC and the expiry of old bounties. */
public final class BountyModule implements PluginModule {

    private final KillToken killToken;
    private final CombatListener combat;

    public BountyModule(KillToken killToken, CombatListener combat) {
        this.killToken = killToken;
        this.combat = combat;
    }

    @Override
    public void enable(ModuleRegistrar registrar) {
        JavaPlugin plugin = registrar.plugin();
        BountyManager bounties = new BountyManager(plugin, killToken);
        registrar.listen(new BountyListener(plugin, bounties));
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> expireOld(plugin, bounties), 200L, 1200L);
        BountyMenu menu = new BountyMenu(plugin, bounties, combat);
        registrar.listen(menu);
        BountyBoardNpc board = new BountyBoardNpc(plugin, menu);
        registrar.listen(board);
        registrar.bindWithTab("bountyboard", new BountyCommand(board, bounties));
    }

    /** Expires old bounties, refunds the tokens and announces it (bounty.broadcast). */
    private void expireOld(JavaPlugin plugin, BountyManager bounties) {
        for (BountyManager.Bounty gone : bounties.expireOld()) {
            Component notice = Component.text("The " + gone.total() + " Kill Token bounty on " + gone.name()
                    + " expired, tokens refunded.", NamedTextColor.YELLOW);
            if (plugin.getConfig().getBoolean("bounty.broadcast", true)) plugin.getServer().broadcast(notice);
        }
    }
}
