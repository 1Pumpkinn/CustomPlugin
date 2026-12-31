package net.rose.customplugin.feature.prestige;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.feature.combat.CombatListener;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;

/**
 * /pv [number]: private vaults, given by permission. customplugin.pv gives one, customplugin.pv.3 gives three, and so
 * on. Contents stay in the same files as before.
 */
public final class PrivateVaults implements Listener, CommandExecutor {

    private static final String PERMISSION = "customplugin.pv";
    private static final int MAX_VAULTS = 9;

    private final Prestige prestige;
    private final CombatListener combat;

    public PrivateVaults(Prestige prestige, CombatListener combat) {
        this.prestige = prestige;
        this.combat = combat;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return true;
        int count = vaultCount(player);
        int number = 1;
        if (args.length > 0) {
            try {
                number = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                number = 0;
            }
        }
        if (combat.isInCombat(player)) {
            player.sendMessage(Component.text("You can't open a vault in combat.", NamedTextColor.RED));
        } else if (number < 1 || number > count) {
            player.sendMessage(Component.text(count == 0 ? "You don't have a private vault."
                    : "Use /pv <1-" + count + ">", NamedTextColor.RED));
        } else {
            player.openInventory(prestige.store.vault(prestige.data(player), number));
        }
        return true;
    }

    /** The highest numbered permission the player has. */
    private static int vaultCount(Player player) {
        for (int number = MAX_VAULTS; number > 1; number--) {
            if (player.hasPermission(PERMISSION + "." + number)) return number;
        }
        return player.hasPermission(PERMISSION) ? 1 : 0;
    }

    /** Saved right after every change (not only on close), so a crash can't duplicate what was taken out. */
    private void saveSoon(Inventory top) {
        if (top.getHolder() instanceof PrestigeStore.Vault vault) {
            Bukkit.getScheduler().runTask(prestige.plugin,
                    () -> prestige.store.save(prestige.store.get(vault.owner)));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        saveSoon(event.getView().getTopInventory());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        saveSoon(event.getView().getTopInventory());
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof PrestigeStore.Vault vault) {
            prestige.store.save(prestige.store.get(vault.owner));
        }
    }
}
