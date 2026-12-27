package net.rose.customplugin.feature.team;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.rose.customplugin.feature.combat.CombatListener;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Team tags in chat, team chat, friendly fire and saving vaults as they are used. */
public final class TeamListener implements Listener {

    private final JavaPlugin plugin;
    private final TeamManager teams;
    private final CombatListener combat;
    /** Players whose normal chat goes to their team. Read from the async chat thread. */
    private final Set<UUID> chatting = ConcurrentHashMap.newKeySet();

    public TeamListener(JavaPlugin plugin, TeamManager teams, CombatListener combat) {
        this.plugin = plugin;
        this.teams = teams;
        this.combat = combat;
    }

    /** Returns whether team chat is now on. */
    boolean toggleChat(UUID player) {
        if (chatting.remove(player)) return false;
        chatting.add(player);
        return true;
    }

    void sendChat(Player player, String message) {
        Team team = teams.teamOf(player.getUniqueId());
        if (team == null) return;
        Component line = Component.text("[Team] ", NamedTextColor.AQUA)
                .append(Component.text(player.getName() + ": ", NamedTextColor.WHITE))
                .append(Component.text(message, NamedTextColor.AQUA));
        teams.broadcast(team, line);
        plugin.getLogger().info("[Team " + team.name() + "] " + player.getName() + ": " + message);
    }

    // After the slur filter (LOWEST), which cancels what may not be said.
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!chatting.contains(player.getUniqueId())) return;
        String message = PlainTextComponentSerializer.plainText().serialize(event.message());
        event.setCancelled(true); // never leaks to public chat, even if they just left the team
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (teams.teamOf(player.getUniqueId()) == null) {
                chatting.remove(player.getUniqueId());
                player.sendMessage(Component.text("You aren't in a team any more, so team chat is off. "
                        + "Your message was not sent.", NamedTextColor.RED));
                return;
            }
            sendChat(player, message);
        });
    }

    // Wraps whatever renderer is already set, so rank prefixes and other chat formats are kept.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPublicChat(AsyncChatEvent event) {
        Team team = teams.teamOf(event.getPlayer().getUniqueId());
        if (team == null) return;
        Component tag = Component.text()
                .append(Component.text("[", NamedTextColor.DARK_GRAY))
                .append(Component.text(team.name(), NamedTextColor.AQUA))
                .append(Component.text("] ", NamedTextColor.DARK_GRAY))
                .build();
        ChatRenderer format = event.renderer();
        event.renderer((source, displayName, message, viewer) -> Component.text()
                .append(tag)
                .append(format.render(source, displayName, message, viewer))
                .build());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        // The causing entity is the shooter for arrows and other projectiles.
        if (!(event.getDamageSource().getCausingEntity() instanceof Player attacker)) return;
        if (!teams.teammates(attacker.getUniqueId(), victim.getUniqueId())) return;
        if (!teams.teamOf(victim.getUniqueId()).friendlyFire) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onVaultClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof TeamManager.Vault vault)) return;
        UUID id = event.getWhoClicked().getUniqueId();
        boolean fighting = event.getWhoClicked() instanceof Player player && combat.isInCombat(player)
                && !player.hasPermission(CombatListener.BYPASS_PERMISSION);
        if (vault.team.role(id) == null || fighting) {
            event.setCancelled(true);
            return;
        }
        teams.markDirty(vault.team); // saved later, after the click has been applied
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onVaultDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof TeamManager.Vault vault)) return;
        Player player = (Player) event.getWhoClicked();
        if (vault.team.role(player.getUniqueId()) == null
                || (combat.isInCombat(player) && !player.hasPermission(CombatListener.BYPASS_PERMISSION))) {
            event.setCancelled(true);
            return;
        }
        teams.markDirty(vault.team);
    }

    @EventHandler
    public void onVaultClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof TeamManager.Vault vault)) return;
        teams.saveNow(vault.team);
        // Save the player too, so a crash is less likely to keep one side of a move and not the other.
        if (event.getPlayer() instanceof Player player && player.isOnline()) player.saveData();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        chatting.remove(event.getPlayer().getUniqueId());
    }
}
