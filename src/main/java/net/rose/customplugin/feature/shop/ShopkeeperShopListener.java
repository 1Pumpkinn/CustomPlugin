package net.rose.customplugin.feature.shop;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Locale;

/**
 * Lets a Shopkeepers NPC open one of this plugin's shops (the weapon shop: {@code shopkeepers.open-shop-names}, the armor shop: {@code shopkeepers.open-armor-shop-names} in config.yml). Shopkeepers
 * can't run commands, so instead of a command the trading screen it is about to open is swapped for the {@link ShopMenu}.
 *
 * <p>No Shopkeepers API is used (so no version breakage): the trading screen is a merchant inventory, the shopkeeper is
 * the NPC the player is looking at, and its name is matched against the config. The Shopkeepers editor is a chest
 * screen, so it still opens as usual.
 */
public final class ShopkeeperShopListener implements Listener {

    private static final int REACH = 8;

    private final JavaPlugin plugin;
    private final ShopMenu menu;
    private final String configKey;

    /** @param configKey the config list of NPC names that open this menu ("shopkeepers.open-shop-names") */
    public ShopkeeperShopListener(JavaPlugin plugin, ShopMenu menu, String configKey) {
        this.plugin = plugin;
        this.menu = menu;
        this.configKey = configKey;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (event.getInventory().getType() != InventoryType.MERCHANT) return;
        if (!(event.getPlayer() instanceof Player player)) return;

        List<String> names = plugin.getConfig().getStringList(configKey);
        if (names.isEmpty()) return;

        Entity target = player.getTargetEntity(REACH);
        if (target == null) return;
        // Every Shopkeepers mob is tagged "shopkeeper"; Citizens NPCs are tagged "NPC".
        if (!target.hasMetadata("shopkeeper") && !target.hasMetadata("NPC")) return;

        String name = normalize(nameOf(target));
        boolean match = false;
        for (String configured : names) {
            if (normalize(configured).equals(name)) {
                match = true;
                break;
            }
        }
        if (!match) return;

        event.setCancelled(true);
        // Opening a screen from inside another screen's open event is unreliable: do it next tick.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) menu.open(player);
        });
    }

    private static String nameOf(Entity entity) {
        Component custom = entity.customName();
        return custom != null ? PlainTextComponentSerializer.plainText().serialize(custom) : entity.getName();
    }

    /** Lower case, without colour codes (&amp;a or the section sign form) and extra spaces. */
    private static String normalize(String text) {
        return text.replaceAll("(?i)[&\u00a7][0-9a-fk-or]", "").trim().toLowerCase(Locale.ROOT);
    }
}
