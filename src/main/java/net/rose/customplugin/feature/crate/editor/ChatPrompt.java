package net.rose.customplugin.feature.crate.editor;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Asks a player to type something in chat: their next message goes to the editor instead of the server. Typing
 * "cancel" (or waiting a minute) gives up.
 */
public final class ChatPrompt implements Listener {

    private static final long TIMEOUT_TICKS = 20L * 60;

    private record Waiting(Consumer<String> answer, Runnable cancel, int id) {
    }

    private final JavaPlugin plugin;
    private final Map<UUID, Waiting> waiting = new HashMap<>();
    private int counter;

    public ChatPrompt(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Closes the player's screen and waits for their next chat message. Runs on the main thread. */
    public void ask(Player player, String question, Consumer<String> answer, Runnable cancel) {
        player.closeInventory();
        player.sendMessage(Component.text(question, NamedTextColor.YELLOW));
        player.sendMessage(Component.text("Type cancel to go back.", NamedTextColor.GRAY));
        Waiting entry = new Waiting(answer, cancel, ++counter);
        Waiting old = waiting.put(player.getUniqueId(), entry);
        if (old != null) old.cancel().run();

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Waiting current = waiting.get(player.getUniqueId());
            if (current != null && current.id() == entry.id()) {
                waiting.remove(player.getUniqueId());
                if (player.isOnline()) {
                    player.sendMessage(Component.text("Timed out.", NamedTextColor.RED));
                    entry.cancel().run();
                }
            }
        }, TIMEOUT_TICKS);
    }

    public boolean isWaiting(Player player) {
        return waiting.containsKey(player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!waiting.containsKey(player.getUniqueId())) return;
        event.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        // chat runs off the main thread; the editor must not
        Bukkit.getScheduler().runTask(plugin, () -> {
            Waiting entry = waiting.remove(player.getUniqueId());
            if (entry == null || !player.isOnline()) return;
            if (text.equalsIgnoreCase("cancel")) entry.cancel().run();
            else entry.answer().accept(text);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        waiting.remove(event.getPlayer().getUniqueId());
    }
}
