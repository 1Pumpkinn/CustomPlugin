package net.rose.customplugin.feature.settings;

import io.netty.channel.Channel;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.adventure.PaperAdventure;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;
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

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cosmetic anonymity: gray skin, the name ??? and the rank Player. Permissions and data are untouched. Staff with BYPASS who turn on
 * {@link Setting#ANON_REVEAL} see the real name and skin, with an icon.
 */
public final class AnonMode implements Listener {

    static final String NAME = "???";
    static final String BYPASS = "customplugin.anon.see";
    private static final float MARKER_HEIGHT = 0.55f;
    private static final String HANDLER = "cp_anon";
    private static final String TEAM = "cp_anon";

    private final JavaPlugin plugin;
    private final PlayerSettings settings;
    private final Set<UUID> anon = ConcurrentHashMap.newKeySet();

    /** Staff who currently see through Anon Mode. Kept here because packets and chat are handled off the main thread. */
    private final Set<UUID> revealing = ConcurrentHashMap.newKeySet();
    /** Real names of anonymous players, for the packet thread. */
    private final Map<UUID, String> names = new ConcurrentHashMap<>();
    /** The icon above each anonymous player, shown only to the staff in {@link #revealing}. */
    private final Map<UUID, TextDisplay> markers = new HashMap<>();

    public AnonMode(JavaPlugin plugin, PlayerSettings settings) {
        this.plugin = plugin;
        this.settings = settings;
        setupNameTag();
        for (Player player : Bukkit.getOnlinePlayers()) {
            updateViewer(player);
            inject(player);
            if (settings.get(player.getUniqueId(), Setting.ANON_MODE)) setAnon(player, true);
        }
        Bukkit.getScheduler().runTaskTimer(plugin, () -> Bukkit.getOnlinePlayers().forEach(this::refreshViewer), 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::updateMarkers, 20L, 2L);
    }

    /** Whether this viewer gets the disguised version of a player. You always see your own disguise. */
    boolean isHiddenFrom(UUID viewer, UUID target) {
        return isAnon(target) && !revealsTo(viewer, target);
    }

    /** Whether this viewer sees an anonymous player as they really are, marked with the icon. */
    boolean revealsTo(UUID viewer, UUID target) {
        return isAnon(target) && !viewer.equals(target) && revealing.contains(viewer);
    }

    /** True if what the player sees changed since the last look. */
    private boolean updateViewer(Player player) {
        boolean reveals = player.hasPermission(BYPASS)
                && settings.get(player.getUniqueId(), Setting.ANON_REVEAL);
        return reveals ? revealing.add(player.getUniqueId()) : revealing.remove(player.getUniqueId());
    }

    /** Sends anonymous players again if the viewer's permission or setting changed. */
    void refreshViewer(Player viewer) {
        if (!updateViewer(viewer)) return;
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (target.equals(viewer) || !isAnon(target.getUniqueId()) || !viewer.canSee(target)) continue;
            viewer.hidePlayer(plugin, target);
            viewer.showPlayer(plugin, target);
        }
    }

    private Component icon() {
        return LegacyComponentSerializer.builder().character('&').hexColors().build()
                .deserialize(plugin.getConfig().getString("anon-mode.staff-icon", "&d☻ Anon "));
    }

    /** The tab list name staff see: the icon, then the real name. */
    net.minecraft.network.chat.Component revealedListName(UUID id) {
        return PaperAdventure.asVanilla(icon()
                .append(Component.text(names.getOrDefault(id, NAME), NamedTextColor.WHITE)));
    }

    private void updateMarkers() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            if (!isAnon(id) || player.isDead() || player.getGameMode() == GameMode.SPECTATOR || player.isInvisible()
                    || player.hasPotionEffect(PotionEffectType.INVISIBILITY)) {
                removeMarker(id);
                continue;
            }
            TextDisplay marker = markers.get(id);
            if (marker == null || !marker.isValid() || !player.getPassengers().contains(marker)) {
                removeMarker(id);
                marker = player.getWorld().spawn(player.getLocation(), TextDisplay.class, made -> {
                    made.setPersistent(false);
                    made.setVisibleByDefault(false);
                    made.setBillboard(Display.Billboard.CENTER);
                    made.setTransformation(new Transformation(new Vector3f(0, MARKER_HEIGHT, 0), new AxisAngle4f(),
                            new Vector3f(1, 1, 1), new AxisAngle4f()));
                });
                player.addPassenger(marker);
                markers.put(id, marker);
            }
            Component text = icon();
            if (!text.equals(marker.text())) marker.text(text);
            marker.setSeeThrough(!player.isSneaking());
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                if (revealsTo(viewer.getUniqueId(), id) && viewer.canSee(player)) viewer.showEntity(plugin, marker);
                else viewer.hideEntity(plugin, marker);
            }
        }
    }

    private void removeMarker(UUID id) {
        TextDisplay marker = markers.remove(id);
        if (marker != null) marker.remove();
    }

    /** Taken off before changing world; the next update puts a new one on. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (event.getFrom().getWorld() != event.getTo().getWorld()) removeMarker(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent event) {
        removeMarker(event.getPlayer().getUniqueId());
    }

    private void tellBypassing(Component original, Player anonPlayer) {
        if (original == null) return;
        Component line = icon().append(original);
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                if (!viewer.equals(anonPlayer) && revealing.contains(viewer.getUniqueId())) viewer.sendMessage(line);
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
        if (value) {
            names.put(player.getUniqueId(), player.getName());
            anon.add(player.getUniqueId());
        } else {
            anon.remove(player.getUniqueId());
            removeMarker(player.getUniqueId());
        }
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
        updateViewer(player);
        inject(player);
        if (!settings.get(player.getUniqueId(), Setting.ANON_MODE)) return;
        names.put(player.getUniqueId(), player.getName());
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
        revealing.remove(player.getUniqueId());
        removeMarker(player.getUniqueId());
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
                return icon()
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
        markers.values().forEach(TextDisplay::remove);
        markers.clear();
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
