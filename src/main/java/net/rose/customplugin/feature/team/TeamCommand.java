package net.rose.customplugin.feature.team;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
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
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** /team and /teamchat (/tc). */
public final class TeamCommand implements CommandExecutor, TabCompleter {

    private static final Pattern VALID_NAME = Pattern.compile("[A-Za-z0-9_]+( [A-Za-z0-9_]+)*");
    private static final int MIN_NAME = 3;
    private static final int MAX_NAME = 24;
    private static final String NAME_RULES = "(" + MIN_NAME + " to " + MAX_NAME + " letters, numbers, _ or spaces)";
    private static final List<String> SUBCOMMANDS = List.of("create", "rename", "color", "icon", "tag", "info",
            "invite", "accept", "deny", "leave", "kick", "promote", "demote", "transfer", "permissions", "disband",
            "ally", "chat", "cords", "coords", "home", "sethome", "delhome", "warp", "setwarp", "delwarp",
            "storage", "vault", "upgrade", "pvp");
    private static final Pattern VALID_WARP = Pattern.compile("[a-z0-9_-]{1,16}");
    /** First words of /team ally, so a team name can't start with one. */
    private static final Set<String> ALLY_ACTIONS = Set.of("accept", "deny", "remove", "list");

    private final JavaPlugin plugin;
    private final TeamManager teams;
    private final TeamListener listener;
    private final TeamUpgrades upgrades;
    private final TeamPermissionsMenu permissionsMenu;
    /** Asking team -> (asked team -> when the request runs out). */
    private final Map<UUID, Map<UUID, Long>> allyRequests = new HashMap<>();
    private final WarpManager warps;
    private final CombatListener combat;
    /** Player invited -> (team id -> when the invite runs out). */
    private final Map<UUID, Map<UUID, Long>> invites = new HashMap<>();

    public TeamCommand(JavaPlugin plugin, TeamManager teams, TeamListener listener, TeamUpgrades upgrades,
                       TeamPermissionsMenu permissionsMenu, WarpManager warps, CombatListener combat) {
        this.plugin = plugin;
        this.teams = teams;
        this.listener = listener;
        this.upgrades = upgrades;
        this.permissionsMenu = permissionsMenu;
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
        boolean leader = team.role(me) == Team.Role.LEADER;
        switch (sub) {
            case "invite" -> invite(player, team, arg);
            case "kick" -> kick(player, team, arg);
            case "leave" -> {
                if (leader) {
                    error(player, "You lead the team. Use /team transfer <player> first, or /team disband.");
                    return;
                }
                teams.removeMember(team, me);
                info(player, Component.text("You left " + team.name() + "."));
                teams.broadcast(team, Component.text(player.getName() + " left the team.", NamedTextColor.YELLOW));
            }
            case "promote", "demote", "transfer" -> changeRole(player, team, sub, args);
            case "disband" -> {
                if (!leader) error(player, "Only the leader can disband the team.");
                else if (!teams.vaultsEmpty(team)) error(player, "Empty the team storage first.");
                else if (!"confirm".equalsIgnoreCase(arg)) error(player, "This can't be undone and upgrades are not refunded. "
                        + "Type /team disband confirm.");
                else {
                    teams.broadcast(team, Component.text(team.name() + " was disbanded.", NamedTextColor.YELLOW));
                    teams.disband(team);
                }
            }
            case "permissions", "perms" -> {
                if (!leader) error(player, "Only the leader can change permissions.");
                else permissionsMenu.open(player, team);
            }
            case "color", "colour" -> color(player, team, arg);
            case "icon" -> icon(player, team, arg);
            case "tag" -> tag(player, team, args);
            case "ally" -> ally(player, team, args);
            case "cords", "coords" -> {
                Location l = player.getLocation();
                teams.broadcast(team, Component.text("[Team] ", NamedTextColor.AQUA)
                        .append(Component.text(player.getName() + " is at " + l.getBlockX() + " " + l.getBlockY()
                                + " " + l.getBlockZ() + " (" + l.getWorld().getName() + ")", NamedTextColor.WHITE)));
            }
            case "chat" -> chat(player, Arrays.copyOfRange(args, 1, args.length));
            case "home" -> {
                if (allowed(player, team, TeamPermission.HOME)) teleportHome(player, team);
            }
            case "warp" -> {
                if (allowed(player, team, TeamPermission.WARP)) warp(player, team, arg);
            }
            case "sethome", "delhome" -> {
                if (!allowed(player, team, TeamPermission.SET_HOME)) return;
                team.home = sub.equals("sethome") ? Team.Spot.of(player.getLocation()) : null;
                teams.saveNow(team);
                announce(team, player.getName() + (team.home == null ? " removed" : " set") + " the team home.");
            }
            case "setwarp", "delwarp" -> editWarp(player, team, sub.equals("setwarp"), arg);
            case "storage", "vault" -> {
                if (allowed(player, team, TeamPermission.STORAGE)) storage(player, team, arg);
            }
            case "upgrade", "upgrades" -> {
                if (!allowed(player, team, TeamPermission.UPGRADE)) return;
                if ("confirm".equalsIgnoreCase(arg)) upgrades.confirm(player, team, args.length > 2 ? args[2] : null);
                else if ("cancel".equalsIgnoreCase(arg)) upgrades.cancel(player);
                else upgrades.offer(player, team);
            }
            case "pvp" -> {
                if (!allowed(player, team, TeamPermission.PVP)) return;
                team.friendlyFire = !team.friendlyFire;
                teams.saveNow(team);
                teams.broadcast(team, Component.text("Teammates " + (team.friendlyFire ? "can now" : "can no longer")
                        + " hit each other. Abilities and passives never hurt teammates.", NamedTextColor.YELLOW));
            }
            default -> error(player, "Unknown subcommand: " + sub);
        }
    }

    private boolean allowed(Player player, Team team, TeamPermission permission) {
        if (team.has(player.getUniqueId(), permission)) return true;
        error(player, "Your rank can't do that.");
        return false;
    }

    private void announce(Team team, String text) {
        teams.broadcast(team, Component.text(text, NamedTextColor.GREEN));
    }

    private void color(Player player, Team team, String arg) {
        if (!allowed(player, team, TeamPermission.APPEARANCE)) return;
        TextColor color = null;
        if (arg != null) {
            color = arg.startsWith("#") ? TextColor.fromHexString(arg)
                    : NamedTextColor.NAMES.value(arg.toLowerCase(Locale.ROOT));
        }
        if (color == null) {
            error(player, "Usage: /team color <name or #RRGGBB>");
            return;
        }
        team.color = color;
        teams.saveNow(team);
        teams.broadcast(team, Component.text("New team tag: ").append(team.tag()));
    }

    private void icon(Player player, Team team, String arg) {
        if (!allowed(player, team, TeamPermission.APPEARANCE)) return;
        if (arg == null) {
            Component list = Component.text("Click an icon: ", NamedTextColor.GOLD);
            for (Map.Entry<String, String> icon : TeamIcons.ALL.entrySet()) {
                list = list.append(Component.text(icon.getValue() + " ", team.color)
                        .hoverEvent(Component.text(icon.getKey()))
                        .clickEvent(ClickEvent.runCommand("/team icon " + icon.getKey())));
            }
            player.sendMessage(list.append(Component.text("[none]", NamedTextColor.RED)
                    .clickEvent(ClickEvent.runCommand("/team icon none"))));
            return;
        }
        String key = arg.toLowerCase(Locale.ROOT);
        String symbol = TeamIcons.ALL.getOrDefault(key, TeamIcons.ALL.containsValue(arg) ? arg : null);
        if (symbol == null && !key.equals("none")) {
            error(player, "Unknown icon. Use /team icon to see them all.");
            return;
        }
        boolean first = team.icon == null;
        team.icon = symbol;
        // A first icon should show up in the tag without a second command.
        if (first && symbol != null && team.tagStyle == Team.TagStyle.TEXT) team.tagStyle = Team.TagStyle.BOTH;
        teams.saveNow(team);
        teams.broadcast(team, Component.text("New team tag: ").append(team.tag()));
    }

    private void tag(Player player, Team team, String[] args) {
        if (!allowed(player, team, TeamPermission.APPEARANCE)) return;
        // Accepts icon, text, both, "icon and text" and "text and icon".
        String type = String.join("", Arrays.copyOfRange(args, 1, args.length)).toLowerCase(Locale.ROOT);
        Team.TagStyle style = switch (type) {
            case "icon" -> Team.TagStyle.ICON;
            case "text" -> Team.TagStyle.TEXT;
            case "both", "iconandtext", "textandicon" -> Team.TagStyle.BOTH;
            default -> null;
        };
        if (style == null) error(player, "Usage: /team tag <icon|text|both>");
        else if (style != Team.TagStyle.TEXT && team.icon == null) error(player, "Pick an icon first with /team icon.");
        else {
            team.tagStyle = style;
            teams.saveNow(team);
            teams.broadcast(team, Component.text("New team tag: ").append(team.tag()));
        }
    }

    private void ally(Player player, Team team, String[] args) {
        String first = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "list";
        boolean action = ALLY_ACTIONS.contains(first);
        if (first.equals("list")) {
            List<String> names = teams.allies(team).stream().map(Team::name).toList();
            info(player, Component.text(names.isEmpty() ? "No allies. Use /team ally <team>."
                    : "Allies: " + String.join(", ", names)));
            return;
        }
        if (!allowed(player, team, TeamPermission.ALLY)) return;
        String name = String.join(" ", Arrays.copyOfRange(args, action ? 2 : 1, args.length)).trim();
        Team other = teams.byName(name);
        if (other == null || other == team) {
            error(player, "Usage: /team ally <team> | accept <team> | deny <team> | remove <team> | list");
            return;
        }
        long now = System.currentTimeMillis();
        boolean theyAsked = allyRequests.getOrDefault(other.id(), Map.of()).getOrDefault(team.id(), 0L) > now;
        if (first.equals("remove")) {
            if (!team.allies.contains(other.id())) error(player, "You aren't allied with " + other.name() + ".");
            else {
                teams.unally(team, other);
                announce(team, "Alliance with " + other.name() + " ended.");
                announce(other, team.name() + " ended the alliance.");
            }
        } else if (first.equals("deny")) {
            if (!theyAsked) error(player, "No request from that team.");
            else {
                allyRequests.get(other.id()).remove(team.id());
                info(player, Component.text("Request denied."));
                announce(other, team.name() + " denied your ally request.");
            }
        } else if (team.allies.contains(other.id())) {
            error(player, "You are already allies.");
        } else if (full(team) || full(other)) {
            error(player, "One of the teams has too many allies.");
        } else if (theyAsked) {
            allyRequests.get(other.id()).remove(team.id());
            teams.ally(team, other);
            announce(team, "You are now allied with " + other.name() + ".");
            announce(other, "You are now allied with " + team.name() + ".");
        } else if (first.equals("accept")) {
            error(player, "No request from that team (it may have run out).");
        } else {
            allyRequests.computeIfAbsent(team.id(), id -> new HashMap<>()).put(other.id(), now + 120_000L);
            info(player, Component.text("Ally request sent to " + other.name() + "."));
            Component request = Component.text(team.name() + " wants to be your ally. ", NamedTextColor.YELLOW)
                    .append(Component.text("[Accept]", NamedTextColor.GREEN, TextDecoration.BOLD)
                            .clickEvent(ClickEvent.runCommand("/team ally accept " + team.name())))
                    .append(Component.text(" "))
                    .append(Component.text("[Deny]", NamedTextColor.RED, TextDecoration.BOLD)
                            .clickEvent(ClickEvent.runCommand("/team ally deny " + team.name())));
            for (UUID id : other.members.keySet()) {
                Player online = Bukkit.getPlayer(id);
                if (online != null && other.has(id, TeamPermission.ALLY)) online.sendMessage(request);
            }
        }
    }

    private boolean full(Team team) {
        return team.allies.size() >= Math.max(0, plugin.getConfig().getInt("teams.max-allies", 3));
    }

    private void create(Player player, String name) {
        if (teams.teamOf(player.getUniqueId()) != null) error(player, "Leave your team first.");
        else if (!validName(name)) error(player, "Usage: /team create <name> " + NAME_RULES);
        else if (blockedName(name)) error(player, "That name isn't allowed.");
        else if (teams.byName(name) != null) error(player, "That name is taken.");
        else {
            teams.create(name, player.getUniqueId());
            info(player, Component.text("Created team " + name + ". You are the leader."));
        }
    }

    private void rename(Player player, String name) {
        Team team = teams.teamOf(player.getUniqueId());
        if (team == null) error(player, "You aren't in a team.");
        else if (!team.has(player.getUniqueId(), TeamPermission.RENAME)) error(player, "Your rank can't rename the team.");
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
        return name != null && name.length() >= MIN_NAME && name.length() <= MAX_NAME && VALID_NAME.matcher(name).matches()
                && !ALLY_ACTIONS.contains(name.split(" ")[0].toLowerCase(Locale.ROOT));
    }

    private void invite(Player player, Team team, String name) {
        if (!allowed(player, team, TeamPermission.INVITE)) return;
        Player target = name == null ? null : Bukkit.getPlayerExact(name);
        if (target == null) error(player, "Usage: /team invite <online player>");
        else if (teams.teamOf(target.getUniqueId()) != null) error(player, target.getName() + " is already in a team.");
        else if (team.members.size() >= teams.slots(team)) error(player, "The team is full. See /team upgrade.");
        else {
            int seconds = Math.max(10, plugin.getConfig().getInt("teams.invite-seconds", 60));
            invites.computeIfAbsent(target.getUniqueId(), id -> new HashMap<>())
                    .put(team.id(), System.currentTimeMillis() + seconds * 1000L);
            info(player, Component.text("Invited " + target.getName() + "."));
            target.sendMessage(inviteMessage(player.getName(), team.name()));
        }
    }

    /** The message an invited player gets, with clickable accept and deny buttons. */
    private static Component inviteMessage(String inviter, String team) {
        return Component.text()
                .append(Component.text(inviter, NamedTextColor.YELLOW))
                .append(Component.text(" invited you to join ", NamedTextColor.GRAY))
                .append(Component.text(team, NamedTextColor.AQUA))
                .appendNewline()
                .append(Component.text("Teammates can't hurt you.", NamedTextColor.GRAY))
                .appendNewline()
                .append(button("[ACCEPT]", NamedTextColor.GREEN, "/team accept " + team, "Click to join " + team))
                .append(Component.text("  "))
                .append(button("[DENY]", NamedTextColor.RED, "/team deny " + team, "Click to turn down the invite"))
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
        if (!allowed(player, team, TeamPermission.KICK)) return;
        UUID target = memberNamed(team, name);
        if (target == null) error(player, "Usage: /team kick <teammate>");
        else if (target.equals(player.getUniqueId())) error(player, "Use /team leave.");
        else if (team.role(target).compareTo(team.role(player.getUniqueId())) >= 0) {
            error(player, "You can only kick lower ranks.");
        } else {
            teams.removeMember(team, target);
            teams.broadcast(team, Component.text(name + " was kicked from the team.", NamedTextColor.YELLOW));
            Player online = Bukkit.getPlayer(target);
            if (online != null) error(online, "You were kicked from " + team.name() + ".");
        }
    }

    private void changeRole(Player player, Team team, String sub, String[] args) {
        UUID me = player.getUniqueId();
        Team.Role mine = team.role(me);
        if (sub.equals("transfer") && mine != Team.Role.LEADER) {
            error(player, "Only the leader can do that.");
            return;
        }
        if (!sub.equals("transfer") && !allowed(player, team, TeamPermission.PROMOTE)) return;
        UUID target = memberNamed(team, args.length > 1 ? args[1] : null);
        if (target == null || target.equals(me)) {
            error(player, "Usage: /team " + sub + " <teammate>" + (sub.equals("transfer") ? "" : " [knight|noble|co-leader]"));
            return;
        }
        Team.Role current = team.role(target);
        Team.Role role;
        if (sub.equals("transfer")) {
            role = Team.Role.LEADER;
        } else if (args.length > 2) {
            String wanted = args[2].replaceAll("[-_]", "");
            role = Arrays.stream(Team.Role.values())
                    .filter(r -> r.name().replace("_", "").equalsIgnoreCase(wanted))
                    .findFirst().orElse(null);
        } else {
            int next = current.ordinal() + (sub.equals("promote") ? 1 : -1);
            role = next < 0 || next >= Team.Role.values().length ? null : Team.Role.values()[next];
        }
        if (!sub.equals("transfer")) {
            if (current.compareTo(mine) >= 0) {
                error(player, "You can only change lower ranks.");
                return;
            }
            boolean wrongWay = role == null || (sub.equals("promote") ? role.compareTo(current) <= 0
                    : role.compareTo(current) >= 0);
            if (wrongWay || role.compareTo(mine) >= 0) {
                error(player, "You can't " + sub + " them to that rank.");
                return;
            }
        }
        team.members.put(target, role);
        if (role == Team.Role.LEADER) team.members.put(me, Team.Role.CO_LEADER);
        teams.closeForbiddenVaults(team);
        teams.saveNow(team);
        announce(team, args[1] + " is now " + role.label() + ".");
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
        player.sendMessage(team.tag().append(Component.text(team.name() + " (" + team.members.size() + "/"
                + teams.slots(team) + ") - level " + team.level, NamedTextColor.GOLD)));
        List<String> allies = teams.allies(team).stream().map(Team::name).toList();
        if (!allies.isEmpty()) {
            player.sendMessage(Component.text("Allies: " + String.join(", ", allies), NamedTextColor.AQUA));
        }
        List<Component> online = new ArrayList<>();
        List<Component> offline = new ArrayList<>();
        for (Map.Entry<UUID, Team.Role> entry : team.members.entrySet()) {
            String name = Bukkit.getOfflinePlayer(entry.getKey()).getName();
            Player member = Bukkit.getPlayer(entry.getKey());
            // Vanished staff are listed as offline to anyone who can't see them.
            boolean active = member != null && player.canSee(member);
            (active ? online : offline).add(Component.text(" - " + (name == null ? entry.getKey() : name) + " ("
                    + entry.getValue().label() + ")",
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

    private void teleportHome(Player player, Team team) {
        if (team.home == null) {
            error(player, "Your team home isn't set. Use /team sethome.");
            return;
        }
        teleport(player, team, TeamPermission.HOME, "team home", () -> team.home);
    }

    private void warp(Player player, Team team, String arg) {
        String name = arg == null ? (team.warps.size() == 1 ? team.warps.keySet().iterator().next() : null)
                : arg.toLowerCase(Locale.ROOT);
        if (name == null || !team.warps.containsKey(name)) {
            error(player, team.warps.isEmpty() ? "No team warps. Use /team setwarp <name>."
                    : "Team warps: " + String.join(", ", team.warps.keySet()));
            return;
        }
        teleport(player, team, TeamPermission.WARP, "team warp " + name, () -> team.warps.get(name));
    }

    private void editWarp(Player player, Team team, boolean set, String arg) {
        if (!allowed(player, team, TeamPermission.SET_WARP)) return;
        String name = arg == null ? "warp" : arg.toLowerCase(Locale.ROOT);
        int max = Math.max(1, plugin.getConfig().getInt("teams.max-warps", 5));
        if (!VALID_WARP.matcher(name).matches()) error(player, "Warp names are 1-16 letters, numbers, _ or -.");
        else if (set && !team.warps.containsKey(name) && team.warps.size() >= max) {
            error(player, "Your team already has " + max + " warps.");
        } else if (!set && !team.warps.containsKey(name)) {
            error(player, "There is no warp called " + name + ".");
        } else {
            if (set) team.warps.put(name, Team.Spot.of(player.getLocation()));
            else team.warps.remove(name);
            teams.saveNow(team);
            announce(team, player.getName() + (set ? " set" : " removed") + " the team warp " + name + ".");
        }
    }

    private void teleport(Player player, Team team, TeamPermission permission, String label, Supplier<Team.Spot> source) {
        UUID me = player.getUniqueId();
        // Checked again when the countdown ends: a kicked or demoted player goes nowhere.
        warps.start(player, label, () -> {
            if (teams.teamOf(me) != team || !team.has(me, permission)) return null;
            Team.Spot spot = source.get();
            if (spot == null) return null;
            World world = Bukkit.getWorld(spot.world());
            return world == null ? null : new Location(world, spot.x(), spot.y(), spot.z(), spot.yaw(), spot.pitch());
        });
    }

    private void storage(Player player, Team team, String arg) {
        if (combat.isInCombat(player) && !player.hasPermission(CombatListener.BYPASS_PERMISSION)) {
            error(player, "You can't open team storage in combat.");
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
        if (number < 1 || number > team.level) error(player, "Usage: /team storage <1-" + team.level + ">");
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
        if (args.length > 3) return List.of();
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        Team team = teams.teamOf(player.getUniqueId());
        String sub = args[0].toLowerCase(Locale.ROOT);
        List<String> options = new ArrayList<>();
        if (args.length == 1) options.addAll(SUBCOMMANDS);
        else if (args.length == 3) {
            if (sub.equals("promote") || sub.equals("demote")) options.addAll(List.of("member", "knight", "noble", "co-leader"));
        } else {
            switch (sub) {
                case "info" -> Bukkit.getOnlinePlayers().stream()
                        .filter(player::canSee)
                        .forEach(p -> options.add(p.getName()));
                case "invite" -> Bukkit.getOnlinePlayers().stream()
                        .filter(player::canSee)
                        .forEach(p -> options.add(p.getName()));
                case "kick", "promote", "demote", "transfer" -> {
                    if (team != null) team.members.keySet().forEach(id -> {
                        String name = Bukkit.getOfflinePlayer(id).getName();
                        if (name != null) options.add(name);
                    });
                }
                case "color", "colour" -> options.addAll(NamedTextColor.NAMES.keys());
                case "icon" -> {
                    options.addAll(TeamIcons.ALL.keySet());
                    options.add("none");
                }
                case "tag" -> options.addAll(List.of("icon", "text", "both"));
                case "ally" -> options.addAll(ALLY_ACTIONS);
                case "warp", "delwarp" -> {
                    if (team != null) options.addAll(team.warps.keySet());
                }
                case "storage", "vault" -> {
                    if (team != null) for (int i = 1; i <= team.level; i++) options.add(String.valueOf(i));
                }
                case "disband" -> options.add("confirm");
                default -> { }
            }
        }
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
    }
}
