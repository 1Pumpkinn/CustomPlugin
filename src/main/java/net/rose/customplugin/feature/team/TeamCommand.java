package net.rose.customplugin.feature.team;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customplugin.feature.chat.SlurDetector;
import net.rose.customplugin.feature.combat.CombatListener;
import net.rose.customplugin.feature.warp.WarpManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/** /team and /teamchat (/tc). */
public final class TeamCommand implements CommandExecutor, TabCompleter {

    private static final Pattern VALID_NAME = Pattern.compile("[A-Za-z0-9_]+( [A-Za-z0-9_]+)*");
    private static final int MIN_NAME = 3;
    private static final int MAX_NAME = 24;
    private static final String NAME_RULES = "(" + MIN_NAME + " to " + MAX_NAME + " letters, numbers, _ or spaces)";
    private static final List<String> SUBCOMMANDS = List.of("create", "invite", "accept", "deny", "leave", "kick",
            "promote", "demote", "transfer", "disband", "info", "chat", "home", "sethome", "delhome", "warp",
            "setwarp", "delwarp", "vault", "upgrade", "pvp", "rename");

    private final JavaPlugin plugin;
    private final TeamManager teams;
    private final TeamListener listener;
    private final TeamUpgradeMenu upgrades;
    private final WarpManager warps;
    private final CombatListener combat;
    /** Player invited -> (team id -> when the invite runs out). */
    private final Map<UUID, Map<UUID, Long>> invites = new HashMap<>();

    public TeamCommand(JavaPlugin plugin, TeamManager teams, TeamListener listener, TeamUpgradeMenu upgrades,
                       WarpManager warps, CombatListener combat) {
        this.plugin = plugin;
        this.teams = teams;
        this.listener = listener;
        this.upgrades = upgrades;
        this.warps = warps;
        this.combat = combat;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            error(sender, "Only a player can use /" + label + ".");
            return true;
        }
        if (command.getName().equalsIgnoreCase("teamchat")) {
            chat(player, args);
            return true;
        }
        if (args.length == 0) {
            error(player, "Usage: /team <" + String.join("|", SUBCOMMANDS) + ">");
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        String arg = args.length > 1 ? args[1] : null;
        // Team names may have spaces, so they are everything after the subcommand.
        String teamName = args.length > 1
                ? String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim().replaceAll(" +", " ")
                : null;
        switch (sub) {
            case "create" -> create(player, teamName);
            case "accept" -> accept(player, teamName);
            case "deny" -> deny(player, teamName);
            case "info" -> info(player, teamName);
            case "rename" -> rename(player, teamName);
            default -> {
                Team team = teams.teamOf(player.getUniqueId());
                if (team == null) {
                    error(player, "You aren't in a team. Use /team create <name>.");
                    return true;
                }
                member(player, team, sub, arg, args);
            }
        }
        return true;
    }

    /** The subcommands that need a team. */
    private void member(Player player, Team team, String sub, String arg, String[] args) {
        UUID me = player.getUniqueId();
        boolean owner = team.role(me) == Team.Role.OWNER;
        switch (sub) {
            case "invite" -> invite(player, team, arg);
            case "kick" -> kick(player, team, arg);
            case "leave" -> {
                if (owner) {
                    error(player, "You own the team. Use /team transfer <player> first, or /team disband.");
                    return;
                }
                teams.removeMember(team, me);
                info(player, Component.text("You left " + team.name() + "."));
                teams.broadcast(team, Component.text(player.getName() + " left the team.", NamedTextColor.YELLOW));
            }
            case "promote", "demote", "transfer" -> changeRole(player, team, sub, arg);
            case "disband" -> {
                if (!owner) error(player, "Only the owner can disband the team.");
                else if (!teams.vaultsEmpty(team)) error(player, "Empty the team vaults first.");
                else if (!"confirm".equalsIgnoreCase(arg)) error(player, "This can't be undone and upgrades are not refunded. "
                        + "Type /team disband confirm.");
                else {
                    teams.broadcast(team, Component.text(team.name() + " was disbanded.", NamedTextColor.YELLOW));
                    teams.disband(team);
                }
            }
            case "chat" -> {
                chat(player, Arrays.copyOfRange(args, 1, args.length));
            }
            case "home" -> teleport(player, team, "team home", false);
            case "warp" -> teleport(player, team, "team warp", true);
            case "sethome", "setwarp", "delhome", "delwarp" -> {
                if (!team.canManage(me)) {
                    error(player, "Only the owner and mods can do that.");
                    return;
                }
                Team.Spot spot = sub.startsWith("set") ? Team.Spot.of(player.getLocation()) : null;
                if (sub.endsWith("home")) team.home = spot;
                else team.warp = spot;
                teams.saveNow(team);
                teams.broadcast(team, Component.text(player.getName() + (spot == null ? " removed" : " set")
                        + " the team " + (sub.endsWith("home") ? "home." : "warp."), NamedTextColor.GREEN));
            }
            case "vault" -> vault(player, team, arg);
            case "upgrade", "upgrades" -> upgrades.open(player, team);
            case "pvp" -> {
                if (!team.canManage(me)) {
                    error(player, "Only the owner and mods can do that.");
                    return;
                }
                team.friendlyFire = !team.friendlyFire;
                teams.saveNow(team);
                teams.broadcast(team, Component.text("Teammates " + (team.friendlyFire ? "can now" : "can no longer")
                        + " hit each other. Abilities and passives never hurt teammates.", NamedTextColor.YELLOW));
            }
            default -> error(player, "Unknown subcommand: " + sub);
        }
    }

    private void create(Player player, String name) {
        if (teams.teamOf(player.getUniqueId()) != null) error(player, "Leave your team first.");
        else if (!validName(name)) error(player, "Usage: /team create <name> " + NAME_RULES);
        else if (blockedName(name)) error(player, "That name isn't allowed.");
        else if (teams.byName(name) != null) error(player, "That name is taken.");
        else {
            teams.create(name, player.getUniqueId());
            info(player, Component.text("Created team " + name + "."));
        }
    }

    private void rename(Player player, String name) {
        Team team = teams.teamOf(player.getUniqueId());
        if (team == null) error(player, "You aren't in a team.");
        else if (team.role(player.getUniqueId()) != Team.Role.OWNER) error(player, "Only the owner can rename the team.");
        else if (!validName(name)) error(player, "Usage: /team rename <new name> " + NAME_RULES);
        else if (blockedName(name)) error(player, "That name isn't allowed.");
        else if (teams.byName(name) != null && teams.byName(name) != team) error(player, "That name is taken.");
        else {
            teams.rename(team, name);
            teams.broadcast(team, Component.text(player.getName() + " renamed the team to " + name + ".",
                    NamedTextColor.GREEN));
        }
    }

    /** Applies to everyone, whatever their permissions and even with the chat filter off. */
    private boolean blockedName(String name) {
        return SlurDetector.standard().isBlockedName(name);
    }

    private static boolean validName(String name) {
        return name != null && name.length() >= MIN_NAME && name.length() <= MAX_NAME && VALID_NAME.matcher(name).matches();
    }

    private void invite(Player player, Team team, String name) {
        if (!team.canManage(player.getUniqueId())) {
            error(player, "Only the owner and mods can invite.");
            return;
        }
        Player target = name == null ? null : Bukkit.getPlayerExact(name);
        if (target == null) error(player, "Usage: /team invite <online player>");
        else if (teams.teamOf(target.getUniqueId()) != null) error(player, target.getName() + " is already in a team.");
        else if (team.members.size() >= teams.slots(team)) error(player, "The team is full. See /team upgrade.");
        else {
            int seconds = Math.max(10, plugin.getConfig().getInt("teams.invite-seconds", 60));
            invites.computeIfAbsent(target.getUniqueId(), id -> new HashMap<>())
                    .put(team.id(), System.currentTimeMillis() + seconds * 1000L);
            info(player, Component.text("Invited " + target.getName() + "."));
            target.sendMessage(inviteMessage(player.getName(), team.name(), seconds));
        }
    }

    /** The boxed-off message an invited player gets, with clickable accept and deny buttons. */
    private static Component inviteMessage(String inviter, String team, int seconds) {
        Component line = Component.text(" ".repeat(44), NamedTextColor.DARK_GRAY, TextDecoration.STRIKETHROUGH);
        return Component.text()
                .append(line).appendNewline()
                .append(Component.text("  \u2694 TEAM INVITE", NamedTextColor.GOLD, TextDecoration.BOLD)).appendNewline()
                .appendNewline()
                .append(Component.text("  " + inviter, NamedTextColor.YELLOW))
                .append(Component.text(" invited you to join ", NamedTextColor.GRAY))
                .append(Component.text(team, NamedTextColor.AQUA, TextDecoration.BOLD)).appendNewline()
                .append(Component.text("  Teammates' abilities can't hurt each other.", NamedTextColor.GRAY))
                .appendNewline()
                .appendNewline()
                .append(Component.text("  "))
                .append(button("[\u2714 ACCEPT]", NamedTextColor.GREEN, "/team accept " + team, "Click to join " + team))
                .append(Component.text("    "))
                .append(button("[\u2716 DENY]", NamedTextColor.RED, "/team deny " + team, "Click to turn down the invite"))
                .appendNewline()
                .append(Component.text("  Expires in " + seconds + " seconds", NamedTextColor.DARK_GRAY,
                        TextDecoration.ITALIC)).appendNewline()
                .append(line)
                .build();
    }

    private static Component button(String label, NamedTextColor color, String command, String hover) {
        return Component.text(label, color, TextDecoration.BOLD)
                .clickEvent(ClickEvent.runCommand(command))
                .hoverEvent(HoverEvent.showText(Component.text(hover, color)));
    }

    /** The team of a running invite, by name, or the only one when no name is given. */
    private Team invitedTo(Player player, String name) {
        Map<UUID, Long> mine = invites.getOrDefault(player.getUniqueId(), Map.of());
        List<Team> open = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Long> entry : mine.entrySet()) {
            if (entry.getValue() < now) continue;
            Team team = teams.byId(entry.getKey());
            if (team != null) open.add(team);
        }
        if (name == null) return open.size() == 1 ? open.getFirst() : null;
        return open.stream().filter(t -> t.name().equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    private void accept(Player player, String name) {
        if (teams.teamOf(player.getUniqueId()) != null) {
            error(player, "Leave your team first.");
            return;
        }
        Team team = invitedTo(player, name);
        if (team == null) error(player, "No matching invite (it may have run out). Use /team accept <team>.");
        else if (team.members.size() >= teams.slots(team)) error(player, "That team is full now.");
        else {
            invites.remove(player.getUniqueId());
            teams.addMember(team, player.getUniqueId());
            teams.broadcast(team, Component.text(player.getName() + " joined the team.", NamedTextColor.GREEN));
        }
    }

    private void deny(Player player, String name) {
        Team team = invitedTo(player, name);
        if (team == null) {
            error(player, "No matching invite.");
            return;
        }
        invites.get(player.getUniqueId()).remove(team.id());
        info(player, Component.text("Invite denied."));
    }

    /** The id of the teammate with this name, online or not. */
    private UUID memberNamed(Team team, String name) {
        if (name == null) return null;
        for (UUID id : team.members.keySet()) {
            if (name.equalsIgnoreCase(Bukkit.getOfflinePlayer(id).getName())) return id;
        }
        return null;
    }

    private void kick(Player player, Team team, String name) {
        if (!team.canManage(player.getUniqueId())) {
            error(player, "Only the owner and mods can kick.");
            return;
        }
        UUID target = memberNamed(team, name);
        if (target == null) error(player, "Usage: /team kick <teammate>");
        else if (target.equals(player.getUniqueId())) error(player, "Use /team leave.");
        else if (team.role(target) == Team.Role.OWNER
                || (team.role(target) == Team.Role.MOD && team.role(player.getUniqueId()) != Team.Role.OWNER)) {
            error(player, "You can't kick them.");
        } else {
            teams.removeMember(team, target);
            teams.broadcast(team, Component.text(name + " was kicked from the team.", NamedTextColor.YELLOW));
            Player online = Bukkit.getPlayer(target);
            if (online != null) error(online, "You were kicked from " + team.name() + ".");
        }
    }

    private void changeRole(Player player, Team team, String sub, String name) {
        if (team.role(player.getUniqueId()) != Team.Role.OWNER) {
            error(player, "Only the owner can do that.");
            return;
        }
        UUID target = memberNamed(team, name);
        if (target == null || target.equals(player.getUniqueId())) {
            error(player, "Usage: /team " + sub + " <teammate>");
            return;
        }
        Team.Role role = switch (sub) {
            case "promote" -> Team.Role.MOD;
            case "demote" -> Team.Role.MEMBER;
            default -> Team.Role.OWNER;
        };
        team.members.put(target, role);
        if (role == Team.Role.OWNER) team.members.put(player.getUniqueId(), Team.Role.MOD);
        teams.saveNow(team);
        teams.broadcast(team, Component.text(name + " is now " + role.name().toLowerCase(Locale.ROOT) + ".",
                NamedTextColor.GREEN));
    }

    private void info(Player player, String query) {
        Team team = query == null ? teams.teamOf(player.getUniqueId()) : teams.byName(query);
        if (team == null && query != null) {
            var other = Bukkit.getOfflinePlayerIfCached(query);
            if (other != null) team = teams.teamOf(other.getUniqueId());
        }
        if (team == null) {
            error(player, query == null ? "You aren't in a team." : "No team found for " + query + ".");
            return;
        }
        player.sendMessage(Component.text(team.name() + " (" + team.members.size() + "/" + teams.slots(team) + ")",
                NamedTextColor.GOLD));
        List<Component> online = new ArrayList<>();
        List<Component> offline = new ArrayList<>();
        for (Map.Entry<UUID, Team.Role> entry : team.members.entrySet()) {
            String name = Bukkit.getOfflinePlayer(entry.getKey()).getName();
            Player member = Bukkit.getPlayer(entry.getKey());
            // Vanished staff are listed as offline to anyone who can't see them.
            boolean active = member != null && player.canSee(member);
            (active ? online : offline).add(Component.text(" - " + (name == null ? entry.getKey() : name) + " ("
                    + entry.getValue().name().toLowerCase(Locale.ROOT) + ")",
                    active ? NamedTextColor.GREEN : NamedTextColor.GRAY));
        }
        section(player, "Online", NamedTextColor.GREEN, online);
        section(player, "Offline", NamedTextColor.GRAY, offline);
    }

    private static void section(Player to, String title, NamedTextColor color, List<Component> lines) {
        if (lines.isEmpty()) return;
        to.sendMessage(Component.text(title + " (" + lines.size() + "):", color, TextDecoration.BOLD));
        lines.forEach(to::sendMessage);
    }

    private void chat(Player player, String[] words) {
        if (teams.teamOf(player.getUniqueId()) == null) {
            error(player, "You aren't in a team.");
        } else if (words.length > 0) {
            listener.sendChat(player, String.join(" ", words));
        } else {
            boolean on = listener.toggleChat(player.getUniqueId());
            info(player, Component.text("Team chat " + (on ? "on." : "off.")));
        }
    }

    private void teleport(Player player, Team team, String label, boolean warp) {
        if ((warp ? team.warp : team.home) == null) {
            error(player, "Your " + label + " isn't set. Use /team set" + (warp ? "warp" : "home") + ".");
            return;
        }
        UUID me = player.getUniqueId();
        // Looked up again when the countdown ends: a kicked player goes nowhere.
        warps.start(player, label, () -> {
            if (teams.teamOf(me) != team) return null;
            Team.Spot spot = warp ? team.warp : team.home;
            if (spot == null) return null;
            World world = Bukkit.getWorld(spot.world());
            return world == null ? null : new Location(world, spot.x(), spot.y(), spot.z(), spot.yaw(), spot.pitch());
        });
    }

    private void vault(Player player, Team team, String arg) {
        if (team.vaultLevel == 0) {
            error(player, "Your team has no vault yet. Buy one in /team upgrade.");
            return;
        }
        if (combat.isInCombat(player) && !player.hasPermission(CombatListener.BYPASS_PERMISSION)) {
            error(player, "You can't open the vault in combat.");
            return;
        }
        int number = 1;
        if (arg != null) {
            try {
                number = Integer.parseInt(arg);
            } catch (NumberFormatException e) {
                number = 0;
            }
        }
        if (number < 1 || number > team.vaultLevel) error(player, "Usage: /team vault <1-" + team.vaultLevel + ">");
        else player.openInventory(teams.vault(team, number));
    }

    private static void error(CommandSender to, String text) {
        to.sendMessage(Component.text(text, NamedTextColor.RED));
    }

    private static void info(CommandSender to, Component text) {
        to.sendMessage(text.color(NamedTextColor.GREEN));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player player) || command.getName().equalsIgnoreCase("teamchat")) return List.of();
        if (args.length > 2) return List.of();
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        Team team = teams.teamOf(player.getUniqueId());
        List<String> options = new ArrayList<>();
        if (args.length == 1) options.addAll(SUBCOMMANDS);
        else {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "info" -> Bukkit.getOnlinePlayers().stream()
                        .filter(player::canSee)
                        .forEach(p -> options.add(p.getName()));
                case "invite" -> Bukkit.getOnlinePlayers().forEach(p -> options.add(p.getName()));
                case "kick", "promote", "demote", "transfer" -> {
                    if (team != null) team.members.keySet().forEach(id -> {
                        String name = Bukkit.getOfflinePlayer(id).getName();
                        if (name != null) options.add(name);
                    });
                }
                case "vault" -> {
                    if (team != null) for (int i = 1; i <= team.vaultLevel; i++) options.add(String.valueOf(i));
                }
                case "disband" -> options.add("confirm");
                default -> { }
            }
        }
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
    }
}
