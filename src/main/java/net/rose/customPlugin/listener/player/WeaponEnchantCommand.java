package net.rose.customPlugin.listener.player;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.item.Legendaries;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Locale;

/**
 * Makes {@code /enchant} work on custom weapons. The vanilla command refuses an enchantment the base item does not
 * support ("can't support that enchantment"); this takes over when the target holds a custom weapon in the main hand
 * and puts the enchantment on it unchecked (Sharpness, Efficiency and so on, at any level up to 255). Anything else
 * (other items, other syntax, no permission) is left to vanilla.
 */
public final class WeaponEnchantCommand implements Listener {

    private static final int MAX_LEVEL = 255;

    private final Legendaries legendaries;

    public WeaponEnchantCommand(Legendaries legendaries) {
        this.legendaries = legendaries;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player sender = event.getPlayer();
        if (!sender.hasPermission("minecraft.command.enchant")) return;

        String[] args = event.getMessage().substring(1).trim().split("\\s+");
        if (args.length < 3 || args.length > 4) return;
        String label = args[0].toLowerCase(Locale.ROOT);
        if (!label.equals("enchant") && !label.equals("minecraft:enchant")) return;

        Player target = resolveTarget(sender, args[1]);
        if (target == null) return;
        ItemStack item = target.getInventory().getItemInMainHand();
        if (legendaries.identify(item) == null) return; // not a custom weapon: vanilla handles it

        Enchantment enchantment = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT)
                .get(args[2].contains(":") ? NamespacedKey.fromString(args[2].toLowerCase(Locale.ROOT))
                        : NamespacedKey.minecraft(args[2].toLowerCase(Locale.ROOT)));
        if (enchantment == null) return; // unknown enchantment: let vanilla print its own error

        int level = 1;
        if (args.length == 4) {
            try {
                level = Integer.parseInt(args[3]);
            } catch (NumberFormatException e) {
                return;
            }
        }
        if (level < 1 || level > MAX_LEVEL) return;

        event.setCancelled(true);
        item.addUnsafeEnchantment(enchantment, level);
        target.getInventory().setItemInMainHand(item);
        sender.sendMessage(Component.text("Applied " + enchantment.getKey().getKey().replace('_', ' ') + " " + level
                + " to " + target.getName() + "'s weapon", NamedTextColor.GREEN));
    }

    /** Only yourself (@s, @p or your own name) or an online player by name; selectors like @a are left to vanilla. */
    private static Player resolveTarget(Player sender, String arg) {
        if (arg.equals("@s") || arg.equals("@p")) return sender;
        if (arg.startsWith("@")) return null;
        return Bukkit.getPlayerExact(arg);
    }
}
