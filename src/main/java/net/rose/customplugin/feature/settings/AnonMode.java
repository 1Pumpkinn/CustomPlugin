package net.rose.customplugin.feature.settings;

import io.netty.channel.Channel;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.adventure.PaperAdventure;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Cosmetic anonymity: gray skin, the name ??? and the rank Player. Permissions and data are untouched. Staff with BYPASS see through it. */
public final class AnonMode implements Listener {

    static final String NAME = "???";
    private static final String BYPASS = "anom-mode-bypass";
    private static final String HANDLER = "cp_anon";
    private static final String TEAM = "cp_anon";

    private final JavaPlugin plugin;
    private final PlayerSettings settings;
    private final Set<UUID> anon = ConcurrentHashMap.newKeySet();

    /** Kept here because packets and chat are handled off the main thread. */
    private final Set<UUID> bypassing = ConcurrentHashMap.newKeySet();

    public AnonMode(JavaPlugin plugin, PlayerSettings settings) {
        this.plugin = plugin;
        this.settings = settings;
        setupNameTag();
        for (Player player : Bukkit.getOnlinePlayers()) {
            updateBypass(player);
            inject(player);
            if (settings.get(player.getUniqueId(), Setting.ANON_MODE)) setAnon(player, true);
        }
        Bukkit.getScheduler().runTaskTimer(plugin, this::checkBypass, 20L, 20L);
    }

    /** Whether this viewer gets the disguised version of a player. You always see your own disguise. */
    boolean isHiddenFrom(UUID viewer, UUID target) {
        return isAnon(target) && (viewer.equals(target) || !bypassing.contains(viewer));
    }

    /** True if the player's bypass permission changed since the last look. */
    private boolean updateBypass(Player player) {
        return player.hasPermission(BYPASS)
                ? bypassing.add(player.getUniqueId())
                : bypassing.remove(player.getUniqueId());
    }

    private void checkBypass() {
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (!updateBypass(viewer)) continue;
            for (Player target : Bukkit.getOnlinePlayers()) {
                if (target.equals(viewer) || !isAnon(target.getUniqueId()) || !viewer.canSee(target)) continue;
                viewer.hidePlayer(plugin, target);
                viewer.showPlayer(plugin, target);
            }
        }
    }

    private void tellBypassing(Component original, Player anonPlayer) {
        if (original == null) return;
        Component line = Component.text("[Anon] ", NamedTextColor.DARK_GRAY).append(original);
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                if (!viewer.equals(anonPlayer) && bypassing.contains(viewer.getUniqueId())) viewer.sendMessage(line);
            }
        });
    }

    public boolean isAnon(UUID id) {
        return anon.contains(id);
    }

    String skinValue() {
        return plugin.getConfig().getString("anon-mode.skin.value", "");
    }

    String skinSignature() {
        return plugin.getConfig().getString("anon-mode.skin.signature", "");
    }

    private Component rankPrefix() {
        return LegacyComponentSerializer.builder().character('&').hexColors().build()
                .deserialize(plugin.getConfig().getString("anon-mode.rank-prefix", "&7Player "));
    }

    private Component fullName() {
        return rankPrefix().append(Component.text(NAME, NamedTextColor.WHITE));
    }

    net.minecraft.network.chat.Component listName() {
        return PaperAdventure.asVanilla(fullName());
    }

    public void setAnon(Player player, boolean value) {
        if (value) anon.add(player.getUniqueId());
        else anon.remove(player.getUniqueId());
        setupNameTag();
        player.displayName(value ? Component.text(NAME) : null);
        player.setPlayerProfile(player.getPlayerProfile());
    }

    private void setupNameTag() {
        Scoreboard scoreboard = Bukkit.getScoreboardManager().getMainScoreboard();
        Team team = scoreboard.getTeam(TEAM);
        if (team == null) team = scoreboard.registerNewTeam(TEAM);
        team.prefix(rankPrefix());
        team.addEntry(NAME);
    }

    private void inject(Player player) {
        Channel channel = ((CraftPlayer) player).getHandle().connection.connection.channel;
        channel.eventLoop().execute(() -> {
            if (channel.pipeline().get(HANDLER) != null) return;
            if (channel.pipeline().get("encoder") != null) {
                channel.pipeline().addAfter("encoder", HANDLER, new AnonPacketHandler(this, player.getUniqueId()));
            } else {
                channel.pipeline().addBefore("packet_handler", HANDLER, new AnonPacketHandler(this, player.getUniqueId()));
            }
        });
    }

    private Component censor(Component message, Player player) {
        if (message == null) return null;
        return message.replaceText(builder -> builder.matchLiteral(player.getName()).replacement(NAME));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        updateBypass(player);
        inject(player);
        if (!settings.get(player.getUniqueId(), Setting.ANON_MODE)) return;
        anon.add(player.getUniqueId());
        player.displayName(Component.text(NAME));
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && isAnon(player.getUniqueId())) setAnon(player, true);
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoinMessage(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!isAnon(player.getUniqueId())) return;
        tellBypassing(event.joinMessage(), player);
        event.joinMessage(censor(event.joinMessage(), player));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        bypassing.remove(player.getUniqueId());
        if (!isAnon(player.getUniqueId())) return;
        tellBypassing(event.quitMessage(), player);
        event.quitMessage(censor(event.quitMessage(), player));
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (Bukkit.getPlayer(player.getUniqueId()) == null) anon.remove(player.getUniqueId());
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        Component original = event.deathMessage();
        Component message = original;
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (isAnon(victim.getUniqueId())) message = censor(message, victim);
        if (killer != null && isAnon(killer.getUniqueId())) message = censor(message, killer);
        event.deathMessage(message);
        if (isAnon(victim.getUniqueId())) tellBypassing(original, victim);
        else if (killer != null && isAnon(killer.getUniqueId())) tellBypassing(original, killer);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        if (!isAnon(event.getPlayer().getUniqueId())) return;
        ChatRenderer format = event.renderer();
        event.renderer((source, displayName, message, viewer) -> {
            boolean seesThrough = viewer instanceof ConsoleCommandSender
                    || viewer instanceof Player reader && !isHiddenFrom(reader.getUniqueId(), source.getUniqueId());
            if (seesThrough) {
                return Component.text("[Anon] ", NamedTextColor.DARK_GRAY)
                        .append(format.render(source, Component.text(source.getName()), message, viewer));
            }
            return Component.text()
                    .append(fullName())
                    .append(Component.text(": ", NamedTextColor.GRAY))
                    .append(message)
                    .build();
        });
    }

    public void shutdown() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Channel channel = ((CraftPlayer) player).getHandle().connection.connection.channel;
            channel.eventLoop().execute(() -> {
                if (channel.pipeline().get(HANDLER) != null) channel.pipeline().remove(HANDLER);
            });
            if (anon.remove(player.getUniqueId()) && !Bukkit.isStopping()) {
                player.displayName(null);
                player.setPlayerProfile(player.getPlayerProfile());
            }
        }
        Team team = Bukkit.getScoreboardManager().getMainScoreboard().getTeam(TEAM);
        if (team != null) team.unregister();
    }
}
