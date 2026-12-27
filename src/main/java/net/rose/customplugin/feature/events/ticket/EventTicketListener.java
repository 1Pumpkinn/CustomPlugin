package net.rose.customplugin.feature.events.ticket;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.api.RightClick;
import net.rose.customplugin.feature.events.EventManager;
import net.rose.customplugin.feature.events.ServerEvent;
import net.rose.customplugin.util.WeaponRewards;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Right-clicking an Event Ticket starts its event at a random spot, like the timer or /event would, and uses the
 * ticket up. If the event is already running the ticket is kept, and if the event turns out not to start (no good
 * spot found) the ticket is given back.
 */
public final class EventTicketListener implements Listener {

    private final JavaPlugin plugin;
    private final EventTicket ticket;
    private final EventManager manager;

    public EventTicketListener(JavaPlugin plugin, EventTicket ticket, EventManager manager) {
        this.plugin = plugin;
        this.ticket = ticket;
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent event) {
        if (!RightClick.isUse(event)) return;
        Player player = event.getPlayer();
        EquipmentSlot hand = event.getHand();
        ItemStack held = hand == EquipmentSlot.OFF_HAND
                ? player.getInventory().getItemInOffHand() : player.getInventory().getItemInMainHand();
        String eventId = ticket.eventOf(held);
        if (eventId == null) return;
        if (RightClick.yieldsToBlock(event)) return; // chests and doors keep working

        event.setCancelled(true);

        ServerEvent chosen = choose(eventId);
        if (chosen == null) {
            player.sendMessage(Component.text(EventTicket.RANDOM.equals(eventId)
                    ? "Every event is already running, keep the ticket for later."
                    : "That event is already running or no longer exists, keep the ticket for later.", NamedTextColor.RED));
            return;
        }

        // One ticket is used up now; it comes back if the event does not start.
        ItemStack used = held.clone();
        used.setAmount(1);
        ItemStack rest = held.getAmount() <= 1 ? null : held.clone();
        if (rest != null) rest.setAmount(held.getAmount() - 1);
        if (hand == EquipmentSlot.OFF_HAND) player.getInventory().setItemInOffHand(rest);
        else player.getInventory().setItemInMainHand(rest);

        UUID id = player.getUniqueId();
        AtomicBoolean refunded = new AtomicBoolean(false);
        plugin.getServer().broadcast(Component.text(player.getName() + " used an Event Ticket to start the "
                + chosen.displayName() + "!", NamedTextColor.GOLD));
        chosen.start(null, message -> {
            Player online = Bukkit.getPlayer(id);
            if (online != null) online.sendMessage(Component.text(message, NamedTextColor.GREEN));
            // The reply comes when the spot is picked (or not found): an event that is not running by then failed.
            if (!chosen.isActive() && online != null && refunded.compareAndSet(false, true)) {
                WeaponRewards.giveOrCraftingGrid(online, used);
                online.sendMessage(Component.text("The event could not start, your ticket was given back.", NamedTextColor.YELLOW));
            }
        });
    }

    /** The event the ticket starts: the one it is tied to, or a random one of those not running. Null if none can start. */
    private ServerEvent choose(String eventId) {
        if (!EventTicket.RANDOM.equals(eventId)) {
            ServerEvent event = manager.byId(eventId);
            return event == null || event.isActive() ? null : event;
        }
        List<ServerEvent> free = new ArrayList<>();
        for (ServerEvent event : manager.events()) {
            if (!event.isActive()) free.add(event);
        }
        return free.isEmpty() ? null : free.get(ThreadLocalRandom.current().nextInt(free.size()));
    }
}
