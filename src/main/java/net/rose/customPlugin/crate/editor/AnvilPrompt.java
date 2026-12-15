package net.rose.customPlugin.crate.editor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MenuType;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.view.AnvilView;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Asks a player to type something in an anvil screen: the text field starts with the current value, and clicking the
 * result takes what is typed. Nothing real is ever in the anvil, so no item can be taken out or left behind. Closing
 * the screen (Esc) gives up. Same idea as {@link ChatPrompt}, but without leaving the menus for the chat.
 */
public final class AnvilPrompt implements Listener {

    private static final int INPUT = 0;
    private static final int RESULT = 2;

    private static final class Session {
        private final AnvilView view;
        private final String initial;
        private final Function<String, String> check;
        private final Consumer<String> answer;
        private final Runnable cancel;
        private boolean finished;

        private Session(AnvilView view, String initial, Function<String, String> check, Consumer<String> answer, Runnable cancel) {
            this.view = view;
            this.initial = initial;
            this.check = check;
            this.answer = answer;
            this.cancel = cancel;
        }
    }

    private final JavaPlugin plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();

    public AnvilPrompt(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Opens the anvil. {@code check} gets the typed text and returns what is wrong with it, or null if it is fine; the
     * result only takes a text that passes. {@code answer} runs (next tick, screen closed) with the accepted text,
     * {@code cancel} when the player closes the screen without one.
     */
    public void ask(Player player, String title, String initial, Function<String, String> check,
                    Consumer<String> answer, Runnable cancel) {
        Session old = sessions.get(player.getUniqueId());
        if (old != null) old.finished = true; // replaced, not cancelled
        player.closeInventory();

        AnvilView view = MenuType.ANVIL.builder()
                .title(Component.text(title))
                .location(player.getLocation())
                .checkReachable(false)
                .build(player);
        if (view == null) {
            player.sendMessage(Component.text("Could not open the anvil.", NamedTextColor.RED));
            cancel.run();
            return;
        }
        view.getTopInventory().setItem(INPUT, paper(Component.text(initial, NamedTextColor.WHITE), List.of(
                line("Type the new value, then click the", NamedTextColor.GRAY),
                line("result on the right.", NamedTextColor.GRAY))));
        sessions.put(player.getUniqueId(), new Session(view, initial, check, answer, cancel));
        player.openInventory(view);
    }

    private static String textOf(Session session) {
        String text = session.view.getRenameText();
        return text == null || text.isBlank() ? session.initial : text.trim();
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private static ItemStack paper(Component name, List<Component> lore) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(name.decoration(TextDecoration.ITALIC, false));
        if (!lore.isEmpty()) meta.lore(new ArrayList<>(lore));
        item.setItemMeta(meta);
        return item;
    }

    // ---- events -----------------------------------------------------------------------------------------------------

    /** The result slot shows what the text would be, or what is wrong with it. */
    @EventHandler
    public void onPrepare(PrepareAnvilEvent event) {
        if (!(event.getView().getPlayer() instanceof Player player)) return;
        Session session = sessions.get(player.getUniqueId());
        if (session == null || player.getOpenInventory().getType() != InventoryType.ANVIL) return;

        String text = textOf(session);
        String error = session.check.apply(text);
        event.setResult(error == null
                ? paper(Component.text(text, NamedTextColor.GREEN), List.of(line("Click to confirm", NamedTextColor.YELLOW)))
                : paper(Component.text(text, NamedTextColor.RED), List.of(line(error, NamedTextColor.RED))));
        event.getView().setRepairCost(0);
    }

    /** Nothing moves in the anvil; clicking the result confirms. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Session session = sessions.get(player.getUniqueId());
        if (session == null || event.getView().getType() != InventoryType.ANVIL) return;
        event.setCancelled(true);
        if (session.finished || event.getRawSlot() != RESULT) return;

        String text = textOf(session);
        String error = session.check.apply(text);
        if (error != null) {
            player.sendMessage(Component.text(error, NamedTextColor.RED));
            return;
        }
        session.finished = true;
        // close and answer outside the click, so the screen is never changed in the middle of it
        Bukkit.getScheduler().runTask(plugin, () -> {
            player.closeInventory();
            session.answer.accept(text);
        });
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (sessions.containsKey(event.getWhoClicked().getUniqueId()) && event.getView().getType() == InventoryType.ANVIL) {
            event.setCancelled(true);
        }
    }

    /** The anvil is emptied before it closes, so the paper is never handed to the player. */
    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        Session session = sessions.get(player.getUniqueId());
        if (session == null || event.getView().getType() != InventoryType.ANVIL) return;
        event.getInventory().clear();
        sessions.remove(player.getUniqueId());
        if (!session.finished) {
            session.finished = true;
            Bukkit.getScheduler().runTask(plugin, session.cancel);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Session session = sessions.remove(event.getPlayer().getUniqueId());
        if (session != null) session.view.getTopInventory().clear();
    }

    /** Server stopping or plugin reloading: every open anvil closes. */
    public void shutdown() {
        for (UUID id : new ArrayList<>(sessions.keySet())) {
            Player player = Bukkit.getPlayer(id);
            Session session = sessions.get(id);
            if (session != null) session.finished = true;
            if (player != null) player.closeInventory();
        }
        sessions.clear();
    }
}
