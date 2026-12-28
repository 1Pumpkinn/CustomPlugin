package net.rose.customplugin.feature.bounty;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.feature.team.TeamManager;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

/** Pays the bounty to the killer (armor or not) into their Bounty Board claim, reminds players about theirs on join. */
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

        if (!plugin.getConfig().getBoolean("bounty.trusted-can-claim", false)) {
            // teammates can't farm each other
            if (TeamManager.protects(killer, victim)) {
                killer.sendMessage(Component.text(victim.getName() + " is on your team or an ally, no bounty paid.",
                        NamedTextColor.RED));
                return;
            }
            // ...and leaving the team right before the kill doesn't work either: there is a wait after leaving
            long wait = TeamManager.bountyWaitRemaining(killer, victim);
            if (wait > 0) {
                killer.sendMessage(Component.text("You and " + victim.getName() + " were teammates recently, "
                        + "no bounty paid. " + formatWait(wait) + ".", NamedTextColor.RED));
                return;
            }
        }

        int paid = bounties.claim(victim.getUniqueId(), killer);
        if (paid <= 0) return;
        killer.playSound(killer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
        Component message = Component.text(killer.getName() + " claimed the " + paid + " Kill Token bounty on "
                + victim.getName() + "!", NamedTextColor.GOLD);
        if (plugin.getConfig().getBoolean("bounty.broadcast", true)) plugin.getServer().broadcast(message);
        else killer.sendMessage(message);
        killer.sendMessage(Component.text(bounties.owedTo(killer.getUniqueId())
                + " Kill Tokens are waiting for you, press Collect at the Bounty Board.", NamedTextColor.YELLOW));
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

    private static String formatWait(long millis) {
        long minutes = (millis + 59_999L) / 60_000L;
        long days = minutes / 1440;
        long hours = (minutes % 1440) / 60;
        long mins = minutes % 60;
        if (days > 0) return days + "d " + hours + "h";
        if (hours > 0) return hours + "h " + mins + "m";
        return Math.max(1, mins) + "m";
    }
}