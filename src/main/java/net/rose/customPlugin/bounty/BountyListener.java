package net.rose.customPlugin.bounty;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.trust.TrustManager;
import net.rose.customPlugin.util.Armor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

/** Pays a bounty to whoever kills the wanted player, and reminds players of theirs when they join. */
public final class BountyListener implements Listener {

    private final JavaPlugin plugin;
    private final BountyManager bounties;

    public BountyListener(JavaPlugin plugin, BountyManager bounties) {
        this.plugin = plugin;
        this.bounties = bounties;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim) || bounties.get(victim.getUniqueId()) == null) return;

        // The same rule as kill token drops: killing someone with no armor on pays nothing.
        if (plugin.getConfig().getBoolean("bounty.require-armor", true) && Armor.isNaked(victim)) {
            killer.sendMessage(Component.text(victim.getName() + " wore no armor, so their bounty stays.", NamedTextColor.RED));
            return;
        }
        // Stops friends from killing each other to cash in.
        if (!plugin.getConfig().getBoolean("bounty.trusted-can-claim", false) && TrustManager.protects(killer, victim)) {
            killer.sendMessage(Component.text("You and " + victim.getName() + " trust each other, so their bounty stays.",
                    NamedTextColor.RED));
            return;
        }

        int paid = bounties.claim(victim.getUniqueId(), killer);
        if (paid <= 0) return;
        killer.playSound(killer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
        Component message = Component.text(killer.getName() + " claimed the " + paid + " Kill Token bounty on "
                + victim.getName() + "!", NamedTextColor.GOLD);
        if (plugin.getConfig().getBoolean("bounty.broadcast", true)) plugin.getServer().broadcast(message);
        else killer.sendMessage(message);
        if (bounties.owedTo(killer.getUniqueId()) > 0) {
            killer.sendMessage(Component.text("Some tokens didn't fit. Collect them at the Bounty Board.", NamedTextColor.YELLOW));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        BountyManager.Bounty bounty = bounties.get(player.getUniqueId());
        if (bounty != null) {
            player.sendMessage(Component.text("There is a " + bounty.total() + " Kill Token bounty on you.", NamedTextColor.RED));
        }
        int owed = bounties.owedTo(player.getUniqueId());
        if (owed > 0) {
            player.sendMessage(Component.text(owed + " Kill Tokens are waiting for you at the Bounty Board.", NamedTextColor.YELLOW));
        }
    }
}
