package net.rose.customPlugin.crate;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The claim menu (/claim): everything a player could not carry when a crate gave it to them (see {@link CrateClaims}).
 * Click an item to take it, or use Claim all; what still does not fit stays in the menu. Players are reminded on
 * join if something is waiting.
 */
public final class CrateClaimMenu implements Listener, CommandExecutor {

    private static final String USE = "customplugin.crate.use";
    private static final int PAGE_SIZE = 45;
    private static final int PREVIOUS = 45;
    private static final int CLAIM_ALL = 49;
    private static final int NEXT = 53;

    /** The open menu: which slot shows which waiting item. */
    private static final class Screen implements InventoryHolder {
        private final Map<Integer, UUID> entries = new HashMap<>();
        private Inventory inventory;
        private int page;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final JavaPlugin plugin;
    private final CrateClaims claims;

    public CrateClaimMenu(JavaPlugin plugin, CrateClaims claims) {
        this.plugin = plugin;
        this.claims = claims;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only a player can do that.", NamedTextColor.RED));
            return true;
        }
        if (!player.hasPermission(USE)) {
            player.sendMessage(Component.text("You can't use crates.", NamedTextColor.RED));
            return true;
        }
        open(player);
        return true;
    }

    public void open(Player player) {
        Screen screen = new Screen();
        screen.inventory = Bukkit.createInventory(screen, 54, Component.text("Rewards to claim", NamedTextColor.DARK_GRAY));
        render(player, screen);
        player.openInventory(screen.inventory);
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    private void render(Player player, Screen screen) {
        Inventory inventory = screen.inventory;
        inventory.clear();
        screen.entries.clear();

        List<CrateClaims.Entry> all = claims.get(player.getUniqueId());
        int pages = Math.max(1, (all.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        screen.page = Math.max(0, Math.min(screen.page, pages - 1));

        for (int slot = 0; slot < PAGE_SIZE; slot++) {
            int index = screen.page * PAGE_SIZE + slot;
            if (index >= all.size()) break;
            CrateClaims.Entry entry = all.get(index);
            inventory.setItem(slot, shown(entry));
            screen.entries.put(slot, entry.id());
        }

        ItemStack filler = named(Material.BLACK_STAINED_GLASS_PANE, Component.text(" "), List.of());
        for (int slot = PAGE_SIZE; slot < 54; slot++) inventory.setItem(slot, filler);

        if (all.isEmpty()) {
            inventory.setItem(22, named(Material.STRUCTURE_VOID, line("Nothing to claim", NamedTextColor.GRAY), List.of()));
        } else {
            inventory.setItem(CLAIM_ALL, named(Material.HOPPER, line("Claim all", NamedTextColor.GREEN), List.of(
                    line(all.size() + " waiting", NamedTextColor.GRAY),
                    line("Takes as many that fits into your inventory", NamedTextColor.GRAY))));
        }
        if (screen.page > 0) {
            inventory.setItem(PREVIOUS, named(Material.ARROW, line("Previous page", NamedTextColor.YELLOW), List.of()));
        }
        if (screen.page < pages - 1) {
            inventory.setItem(NEXT, named(Material.ARROW, line("Next page", NamedTextColor.YELLOW), List.of()));
        }
    }

    private static ItemStack shown(CrateClaims.Entry entry) {
        ItemStack item = entry.item();
        ItemMeta meta = item.getItemMeta();
        List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
        lore.add(Component.empty());
        lore.add(line("From: " + entry.source(), NamedTextColor.GRAY));
        lore.add(line("Click to claim", NamedTextColor.YELLOW));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack named(Material material, Component name, List<Component> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(name);
        if (!lore.isEmpty()) meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    // ---- claiming ---------------------------------------------------------------------------------------------------

    /** Moves as much of the waiting item as fits into the inventory; the rest stays waiting. Returns how many items moved. */
    private int give(Player player, CrateClaims.Entry entry) {
        ItemStack item = entry.item();
        int before = item.getAmount();
        Map<Integer, ItemStack> left = player.getInventory().addItem(item);
        int rest = 0;
        for (ItemStack stack : left.values()) rest += stack.getAmount();
        if (rest >= before) return 0; // no room at all, nothing changes
        claims.settle(player.getUniqueId(), entry, left.values());
        return before - rest;
    }

    private void claimOne(Player player, UUID entryId) {
        for (CrateClaims.Entry entry : claims.get(player.getUniqueId())) {
            if (!entry.id().equals(entryId)) continue;
            if (give(player, entry) > 0) {
                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1f);
            } else {
                noRoom(player);
            }
            return;
        }
    }

    private void claimAll(Player player) {
        int moved = 0;
        for (CrateClaims.Entry entry : claims.get(player.getUniqueId())) {
            int got = give(player, entry);
            if (got == 0) {
                noRoom(player);
                break;
            }
            moved += got;
        }
        if (moved > 0) player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1f);
    }

    private static void noRoom(Player player) {
        player.sendMessage(Component.text("Your inventory is full. Make some room and try again.", NamedTextColor.RED));
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1f);
    }

    // ---- events -----------------------------------------------------------------------------------------------------

    /** Nothing can be put into or moved around in the menu; the buttons and items run from here. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder(false) instanceof Screen screen)) return; // false: no snapshot of chests etc.
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() != top) return;

        int slot = event.getSlot();
        if (slot == PREVIOUS && screen.page > 0) {
            screen.page--;
        } else if (slot == NEXT) {
            screen.page++;
        } else if (slot == CLAIM_ALL && claims.count(player.getUniqueId()) > 0) {
            claimAll(player);
        } else {
            UUID entry = screen.entries.get(slot);
            if (entry == null) return;
            claimOne(player, entry);
        }
        render(player, screen);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Screen) event.setCancelled(true);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            int waiting = claims.count(player.getUniqueId());
            if (!player.isOnline() || waiting == 0) return;
            player.sendMessage(Component.text("You have " + waiting + " reward" + (waiting == 1 ? "" : "s")
                            + " waiting. ", NamedTextColor.GOLD)
                    .append(Component.text("Click here or use /claim.", NamedTextColor.YELLOW)
                            .clickEvent(ClickEvent.runCommand("/claim"))));
        }, 60L);
    }
}
