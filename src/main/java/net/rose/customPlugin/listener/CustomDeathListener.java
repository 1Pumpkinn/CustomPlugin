package net.rose.customPlugin.listener;

import net.rose.customPlugin.api.registry.Customs;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** Tells the whole server when a player dies carrying one of the custom weapons. */
public final class CustomDeathListener implements Listener {

    private final JavaPlugin plugin;
    private final Customs customs;

    public CustomDeathListener(JavaPlugin plugin, Customs customs) {
        this.plugin = plugin;
        this.customs = customs;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        List<Component> carried = customs.carriedBy(victim);
        if (carried.isEmpty()) return;

        Component message = Component.text()
                .append(victim.name().color(NamedTextColor.WHITE))
                .append(Component.text(" died with the ", NamedTextColor.GRAY))
                .append(Component.join(JoinConfiguration.separators(
                        Component.text(", ", NamedTextColor.GRAY), Component.text(" and ", NamedTextColor.GRAY)), carried)) .build();

        // One tick later, so it lands under the vanilla death message instead of above it.
        plugin.getServer().getScheduler().runTask(plugin, () -> plugin.getServer().broadcast(message));
    }
}
