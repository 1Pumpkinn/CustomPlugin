package net.rose.customplugin.feature.events.ticket;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * The Event Ticket item: right-click it to start a server event. It is tied to one event (its id is saved on the
 * item) or to {@link #RANDOM}, which starts whichever event is not running. See {@link EventTicketListener}.
 */
public final class EventTicket {

    /** The ticket's event when it is not tied to one: any event that is not already running. */
    public static final String RANDOM = "random";

    private final JavaPlugin plugin;
    private final NamespacedKey key;

    public EventTicket(JavaPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "event_ticket");
    }

    /**
     * @param eventId   the event's id ("capture", "supplydrop") or {@link #RANDOM}
     * @param eventName what the lore calls the event (ignored for a random ticket)
     */
    public ItemStack create(String eventId, String eventName, int amount) {
        ItemStack item = new ItemStack(Material.PAPER, amount);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Event Ticket", NamedTextColor.GOLD, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        String what = RANDOM.equals(eventId) ? "a random event" : "the " + eventName;
        meta.lore(List.of(
                Component.text("Right-click to start " + what, NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("The ticket is used up when the event starts", NamedTextColor.DARK_GRAY)
                        .decoration(TextDecoration.ITALIC, false)));
        meta.setItemModel(new NamespacedKey(plugin, "event_ticket")); // resource pack model: customplugin:event_ticket
        meta.setEnchantmentGlintOverride(false);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, eventId);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isTicket(ItemStack item) {
        return eventOf(item) != null;
    }

    /** The event id the ticket is tied to ({@link #RANDOM} for any), or null if the item is not a ticket. */
    public String eventOf(ItemStack item) {
        if (item == null || item.getType() != Material.PAPER || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }
}
