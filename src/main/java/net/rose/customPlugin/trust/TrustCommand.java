package net.rose.customPlugin.trust;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * /trust &lt;player&gt; asks a player to trust you: they get a chat message with clickable [Accept] and [Deny] buttons
 * (/trust accept|deny &lt;player&gt;). When they accept, you trust each other and your weapon abilities and passives
 * can't hurt each other (see {@link TrustManager}). /trust &lt;player&gt; on someone you already trust stops trusting
 * them <em>for both of you</em> (trusting again needs a new request they accept or deny), and /trust list shows who
 * you trust. A request runs out after {@link #REQUEST_SECONDS} seconds.
 */
public final class TrustCommand implements CommandExecutor, TabCompleter {

    private static final int REQUEST_SECONDS = 60;

    private final TrustManager trust;
    /** Player asked -> (who asked -> when the request runs out, System.currentTimeMillis). */
    private final Map<UUID, Map<UUID, Long>> requests = new HashMap<>();

    public TrustCommand(TrustManager trust) {
        this.trust = trust;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only a player can use /" + label + ".", NamedTextColor.RED));
            return true;
        }
        if (args.length == 0) {
            player.sendMessage(Component.text("Usage: /" + label + " <player> | list | accept <player> | deny <player>", NamedTextColor.RED));
            return true;
        }
        if (args[0].equalsIgnoreCase("list")) {
            list(player);
            return true;
        }
        if ((args[0].equalsIgnoreCase("accept") || args[0].equalsIgnoreCase("deny")) && args.length >= 2) {
            answer(player, args[1], args[0].equalsIgnoreCase("accept"));
            return true;
        }

        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            // Not online: they can still be untrusted by name if you trust them.
            UUID offline = trustedByName(player, args[0]);
            if (offline == null) {
                player.sendMessage(Component.text("Player not found: " + args[0], NamedTextColor.RED));
                return true;
            }
            trust.removeBoth(player.getUniqueId(), offline);
            clearRequests(player.getUniqueId(), offline);
            player.sendMessage(Component.text("You no longer trust " + args[0], NamedTextColor.YELLOW));

            return true;
        }
        if (target.equals(player)) {
            player.sendMessage(Component.text("You can't trust yourself.", NamedTextColor.RED));
            return true;
        }

        UUID me = player.getUniqueId();
        UUID them = target.getUniqueId();
        if (trust.trusts(me, them) || trust.trusts(them, me)) {
            // Untrusting ends it for both players; trusting again means asking again.
            trust.removeBoth(me, them);
            clearRequests(me, them);
            player.sendMessage(Component.text("You no longer trust " + target.getName(), NamedTextColor.YELLOW));
            target.sendMessage(Component.text(player.getName() + " untrusted you.",
                    NamedTextColor.YELLOW));
            return true;
        }

        // Unanswered requests would otherwise stay until the next restart.
        long time = System.currentTimeMillis();
        requests.values().forEach(asked -> asked.values().removeIf(ends -> ends < time));
        requests.values().removeIf(Map::isEmpty);
        requests.computeIfAbsent(them, id -> new HashMap<>())
                .put(me, System.currentTimeMillis() + REQUEST_SECONDS * 1000L);
        player.sendMessage(Component.text("Trust request sent to " + target.getName() + ". It runs out in "
                + REQUEST_SECONDS + " seconds.", NamedTextColor.YELLOW));

        Component accept = Component.text("[Accept]", NamedTextColor.GREEN, TextDecoration.BOLD)
                .clickEvent(ClickEvent.runCommand("/" + label + " accept " + player.getName()))
                .hoverEvent(HoverEvent.showText(Component.text("Trust " + player.getName(), NamedTextColor.GREEN)));
        Component deny = Component.text("[Deny]", NamedTextColor.RED, TextDecoration.BOLD)
                .clickEvent(ClickEvent.runCommand("/" + label + " deny " + player.getName()))
                .hoverEvent(HoverEvent.showText(Component.text("Refuse " + player.getName(), NamedTextColor.RED)));
        target.sendMessage(Component.text(player.getName() + " wants to trust you your abilities and passives would "
                + "no longer hurt each other. ", NamedTextColor.YELLOW)
                .append(accept).append(Component.text(" ")).append(deny));
        return true;
    }

    /** The asked player's answer to a request, from the chat buttons or typed. */
    private void answer(Player player, String requesterName, boolean accept) {
        Player requester = Bukkit.getPlayerExact(requesterName);
        if (requester == null) {
            requests.remove(player.getUniqueId());
            player.sendMessage(Component.text("That player is no longer online.", NamedTextColor.RED));
            return;
        }
        Map<UUID, Long> mine = requests.get(player.getUniqueId());
        Long ends = mine == null ? null : mine.remove(requester.getUniqueId());
        if (ends == null || ends < System.currentTimeMillis()) {
            player.sendMessage(Component.text("You have no trust request from " + requester.getName()
                    + " (it may have run out).", NamedTextColor.RED));
            return;
        }

        if (!accept) {
            player.sendMessage(Component.text("You denied " + requester.getName() + "'s trust request.", NamedTextColor.YELLOW));
            requester.sendMessage(Component.text(player.getName() + " denied your trust request.", NamedTextColor.RED));
            return;
        }
        trust.add(player.getUniqueId(), requester.getUniqueId());
        trust.add(requester.getUniqueId(), player.getUniqueId());
        bothTrust(player, requester);
    }

    /** Drops any pending trust request between the two players, in either direction. */
    private void clearRequests(UUID a, UUID b) {
        Map<UUID, Long> toA = requests.get(a);
        if (toA != null) toA.remove(b);
        Map<UUID, Long> toB = requests.get(b);
        if (toB != null) toB.remove(a);
    }

    /** The id of the player this player trusts with this name (online or not), or null. */
    private UUID trustedByName(Player player, String name) {
        for (UUID id : trust.trustedBy(player.getUniqueId())) {
            String known = Bukkit.getOfflinePlayer(id).getName();
            if (known != null && known.equalsIgnoreCase(name)) return id;
        }
        return null;
    }

    private static void bothTrust(Player a, Player b) {
        a.sendMessage(Component.text("You and " + b.getName()
                + " are now trusted.", NamedTextColor.GREEN));
        b.sendMessage(Component.text("You and " + a.getName()
                + " are now trusted.", NamedTextColor.GREEN));
    }

    private void list(Player player) {
        var ids = trust.trustedBy(player.getUniqueId());
        if (ids.isEmpty()) {
            player.sendMessage(Component.text("You don't trust anyone.", NamedTextColor.YELLOW));
            return;
        }
        player.sendMessage(Component.text("You trust:", NamedTextColor.GOLD));
        for (UUID id : ids) {
            OfflinePlayer other = Bukkit.getOfflinePlayer(id);
            String name = other.getName() == null ? id.toString() : other.getName();
            boolean both = trust.trusts(id, player.getUniqueId());
            player.sendMessage(Component.text(" - " + name + (both ? " (trusts you back)" : " (not trusting you back yet)"),
                    both ? NamedTextColor.GREEN : NamedTextColor.GRAY));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 2 && (args[0].equalsIgnoreCase("accept") || args[0].equalsIgnoreCase("deny"))) {
            return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        }
        if (args.length != 1) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        if ("list".startsWith(prefix)) out.add("list");
        if ("accept".startsWith(prefix)) out.add("accept");
        if ("deny".startsWith(prefix)) out.add("deny");
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getName().toLowerCase(Locale.ROOT).startsWith(prefix) && !online.equals(sender)) out.add(online.getName());
        }
        return out;
    }
}
