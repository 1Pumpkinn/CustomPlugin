package net.rose.customplugin.feature.team;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customplugin.weapon.killtoken.KillToken;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** /team upgrade: each level adds member slots and a storage page, paid in Kill Tokens after a click in chat. */
public final class TeamUpgrades {

    private static final long CONFIRM_MILLIS = 30_000;

    private record Pending(UUID team, int level, int cost, long expires) {
    }

    private final TeamManager teams;
    private final KillToken killToken;
    private final Map<UUID, Pending> pending = new HashMap<>();

    public TeamUpgrades(TeamManager teams, KillToken killToken) {
        this.teams = teams;
        this.killToken = killToken;
    }

    /** Sends the confirmation message for the next level. */
    void offer(Player player, Team team) {
        int cost = teams.nextCost(team);
        if (cost < 0) {
            player.sendMessage(Component.text("Your team is at the highest level (" + team.level + ").",
                    NamedTextColor.GREEN));
            return;
        }
        int next = team.level + 1;
        pending.put(player.getUniqueId(),
                new Pending(team.id(), next, cost, System.currentTimeMillis() + CONFIRM_MILLIS));
        int slots = teams.slots(team);
        player.sendMessage(Component.text("Upgrade to level " + next + " for " + cost + " Kill Tokens?",
                NamedTextColor.GOLD));
        player.sendMessage(Component.text("Member slots " + slots + " -> " + (slots + teams.slotsPerLevel())
                + ", storage pages " + team.level + " -> " + next, NamedTextColor.GRAY));
        player.sendMessage(Component.text("[CONFIRM LEVEL " + next + "]", NamedTextColor.GREEN, TextDecoration.BOLD)
                .clickEvent(ClickEvent.runCommand("/team upgrade confirm " + next))
                .append(Component.text("  "))
                .append(Component.text("[CANCEL]", NamedTextColor.RED, TextDecoration.BOLD)
                        .clickEvent(ClickEvent.runCommand("/team upgrade cancel"))));
    }

    void confirm(Player player, Team team, String level) {
        Pending offer = pending.remove(player.getUniqueId());
        // A teammate may have bought the level, or the price changed, since the message was sent.
        if (offer == null || offer.expires() < System.currentTimeMillis() || !offer.team().equals(team.id())
                || !String.valueOf(offer.level()).equals(level) || offer.level() != team.level + 1
                || offer.cost() != teams.nextCost(team)) {
            player.sendMessage(Component.text("That confirmation is out of date. Use /team upgrade again.",
                    NamedTextColor.RED));
            return;
        }
        if (!killToken.take(player.getInventory(), offer.cost())) {
            player.sendMessage(Component.text("You need " + offer.cost() + " Kill Tokens in your inventory.",
                    NamedTextColor.RED));
            return;
        }
        team.level = offer.level();
        teams.saveNow(team);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
        teams.broadcast(team, Component.text(player.getName() + " upgraded the team to level " + team.level + " ("
                + teams.slots(team) + " slots, " + team.level + " storage pages).", NamedTextColor.GREEN));
    }

    void cancel(Player player) {
        if (pending.remove(player.getUniqueId()) != null) {
            player.sendMessage(Component.text("Upgrade cancelled.", NamedTextColor.YELLOW));
        }
    }
}
