package net.rose.customPlugin.bounty;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customPlugin.combat.CombatListener;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Bounty Board's three screens: the list of bounties, the player picker and the amount picker. Every click is
 * cancelled; each screen remembers what its own buttons do.
 */
public final class BountyMenu implements Listener {

    private static final int PAGE_SIZE = 45;
    private static final String OWN_BOUNTY_MESSAGE = "You can't add to the bounty on your own head.";

    /** Marks an inventory as one of this menu's screens and holds its buttons. */
    private static final class Screen implements InventoryHolder {
        private final Map<Integer, Runnable> buttons = new HashMap<>();
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        private void button(int slot, ItemStack icon, Runnable action) {
            inventory.setItem(slot, icon);
            buttons.put(slot, action);
        }
    }

    private final JavaPlugin plugin;
    private final BountyManager bounties;
    private final CombatListener combat;

    public BountyMenu(JavaPlugin plugin, BountyManager bounties, CombatListener combat) {
        this.plugin = plugin;
        this.bounties = bounties;
        this.combat = combat;
    }

    // ---- screens ----------------------------------------------------------------------------------------------------

    public void open(Player player) {
        openBoard(player, 0);
    }

    private void openBoard(Player player, int requested) {
        List<BountyManager.Bounty> list = bounties.all();
        int page = clampPage(requested, list.size());
        Screen screen = screen(54, "Bounty Board");

        for (int slot = 0; slot < PAGE_SIZE && page * PAGE_SIZE + slot < list.size(); slot++) {
            BountyManager.Bounty bounty = list.get(page * PAGE_SIZE + slot);
            boolean own = bounty.target().equals(player.getUniqueId());
            List<Component> lore = new ArrayList<>();
            lore.add(line("Bounty: " + bounty.total() + " Kill Tokens", NamedTextColor.GOLD));
            lore.add(line(Bukkit.getPlayer(bounty.target()) != null ? "Online" : "Offline", NamedTextColor.DARK_GRAY));
            long left = bounties.remainingMillis(bounty);
            if (left >= 0) {
                lore.add(line("Expires in " + duration(left) + " unless someone adds to it",
                        left < 86_400_000L ? NamedTextColor.RED : NamedTextColor.GRAY));
            }
            lore.add(Component.empty());
            lore.add(own ? line("This one is on you", NamedTextColor.RED) : line("Click to add to it", NamedTextColor.GREEN));
            screen.button(slot, head(bounty.target(), bounty.name(), lore), own
                    ? () -> fail(player, OWN_BOUNTY_MESSAGE)
                    : () -> openAmount(player, bounty.target(), bounty.name(), bounties.minimum()));
        }
        if (list.isEmpty()) {
            screen.inventory.setItem(22, icon(Material.PAPER, "No bounties yet", NamedTextColor.GRAY));
        }

        paging(screen, page, list.size(), next -> openBoard(player, next));
        pageLabel(screen, page, list.size());
        screen.button(49, icon(Material.WRITABLE_BOOK, "Place a bounty", NamedTextColor.GREEN,
                        line("You have " + bounties.tokensOf(player) + " Kill Tokens", NamedTextColor.GRAY)),
                () -> openPlayers(player, 0));
        int owed = bounties.owedTo(player.getUniqueId());
        if (owed > 0) {
            screen.button(51, icon(Material.CHEST, "Collect " + owed + " Kill Tokens", NamedTextColor.GOLD), () -> {
                if (bounties.collect(player) == 0) {
                    fail(player, "Make room in your inventory first.");
                }
                openBoard(player, page);
            });
        }
        player.openInventory(screen.inventory);
    }

    private void openPlayers(Player player, int requested) {
        List<Player> others = new ArrayList<>(Bukkit.getOnlinePlayers());
        others.removeIf(other -> other.equals(player) || !player.canSee(other)); // vanished staff stay hidden
        others.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
        int page = clampPage(requested, others.size());
        Screen screen = screen(54, "Who is wanted?");

        for (int slot = 0; slot < PAGE_SIZE && page * PAGE_SIZE + slot < others.size(); slot++) {
            Player other = others.get(page * PAGE_SIZE + slot);
            UUID id = other.getUniqueId();
            String name = other.getName();
            BountyManager.Bounty bounty = bounties.get(id);
            screen.button(slot, head(id, name, List.of(
                            line("Current bounty: " + (bounty == null ? 0 : bounty.total()), NamedTextColor.GRAY))),
                    () -> openAmount(player, id, name, bounties.minimum()));
        }
        if (others.isEmpty()) {
            screen.inventory.setItem(22, icon(Material.PAPER, "Nobody else is online", NamedTextColor.GRAY));
        }

        paging(screen, page, others.size(), next -> openPlayers(player, next));
        pageLabel(screen, page, others.size());
        screen.button(49, icon(Material.ARROW, "Back", NamedTextColor.YELLOW), () -> openBoard(player, 0));
        player.openInventory(screen.inventory);
    }

    private void openAmount(Player player, UUID target, String name, int requested) {
        if (player.getUniqueId().equals(target)) {
            fail(player, OWN_BOUNTY_MESSAGE);
            openBoard(player, 0);
            return;
        }
        int have = bounties.tokensOf(player);
        int min = bounties.minimum();
        int amount = Math.max(min, Math.min(requested, Math.max(min, have)));
        boolean affordable = have >= amount;
        Screen screen = screen(27, "Bounty on " + name);

        int[] slots = {9, 10, 11, 15, 16, 17};
        int[] steps = {-32, -10, -1, 1, 10, 32};
        for (int i = 0; i < slots.length; i++) {
            int step = steps[i];
            Material pane = step < 0 ? Material.RED_STAINED_GLASS_PANE : Material.LIME_STAINED_GLASS_PANE;
            screen.button(slots[i], icon(pane, (step > 0 ? "+" : "") + step, step < 0 ? NamedTextColor.RED : NamedTextColor.GREEN),
                    () -> openAmount(player, target, name, amount + step));
        }
        List<Component> info = new ArrayList<>(List.of(
                line("Adding: " + amount + " Kill Tokens", NamedTextColor.GOLD),
                line("You have " + have, NamedTextColor.GRAY)));
        if (bounties.expireDays() > 0) {
            info.add(line("Resets the bounty's timer to " + bounties.expireDays() + " days", NamedTextColor.DARK_GRAY));
        }
        screen.inventory.setItem(13, head(target, name, info));
        screen.button(18, icon(Material.ARROW, "Back", NamedTextColor.YELLOW), () -> openBoard(player, 0));
        screen.button(22, affordable
                        ? icon(Material.EMERALD_BLOCK, "Place " + amount + " Kill Tokens", NamedTextColor.GREEN,
                        line("This can't be undone", NamedTextColor.GRAY))
                        : icon(Material.BARRIER, "Not enough Kill Tokens", NamedTextColor.RED),
                () -> confirm(player, target, name, amount));
        player.openInventory(screen.inventory);
    }

    private void confirm(Player player, UUID target, String name, int amount) {
        // Otherwise a player about to die could empty their tokens into the board so the killer gets none.
        if (combat.isInCombat(player) && !player.hasPermission(CombatListener.BYPASS_PERMISSION)) {
            fail(player, "You can't place bounties while in combat.");
            return;
        }
        if (player.getUniqueId().equals(target)) {
            fail(player, OWN_BOUNTY_MESSAGE);
            openBoard(player, 0);
            return;
        }
        if (!bounties.place(player, target, name, amount)) {
            fail(player, "You don't have enough Kill Tokens.");
            openAmount(player, target, name, amount);
            return;
        }
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.4f);
        Component message = Component.text(player.getName() + " put " + amount + " Kill Tokens on " + name
                + "'s head! Bounty: " + bounties.get(target).total(), NamedTextColor.GOLD);
        if (plugin.getConfig().getBoolean("bounty.broadcast", true)) {
            plugin.getServer().broadcast(message);
        } else {
            player.sendMessage(message);
            Player wanted = Bukkit.getPlayer(target);
            if (wanted != null) wanted.sendMessage(message);
        }
        openBoard(player, 0);
    }

    // ---- clicks -----------------------------------------------------------------------------------------------------

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Screen screen)) return;
        event.setCancelled(true); // nothing can be taken out of, put into or moved around in the menu

        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!screen.inventory.equals(event.getClickedInventory())) return;
        ClickType click = event.getClick();
        if (click != ClickType.LEFT && click != ClickType.RIGHT) return; // no double or number key repeats

        Runnable action = screen.buttons.get(event.getSlot());
        if (action == null) return;
        // Opening another screen from inside the click event is not safe, so it runs on the next tick.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            // Only if that screen is still open: two quick clicks must not place a bounty twice.
            Player player = (Player) event.getWhoClicked();
            if (player.isOnline() && player.getOpenInventory().getTopInventory().getHolder(false) == screen) {
                action.run();
            }
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Screen) event.setCancelled(true);
    }

    // ---- items ------------------------------------------------------------------------------------------------------

    private interface PageOpener {
        void open(int page);
    }

    private static Screen screen(int size, String title) {
        Screen screen = new Screen();
        screen.inventory = Bukkit.createInventory(screen, size, Component.text(title, NamedTextColor.DARK_GRAY));
        ItemStack filler = icon(Material.BLACK_STAINED_GLASS_PANE, " ", NamedTextColor.GRAY);
        for (int slot = size == 54 ? PAGE_SIZE : 0; slot < size; slot++) screen.inventory.setItem(slot, filler);
        return screen;
    }

    /** Previous/Next buttons are always drawn (greyed out when there is no such page) so paging is easy to spot. */
    private static void paging(Screen screen, int page, int entries, PageOpener opener) {
        if (page > 0) {
            screen.button(45, icon(Material.ARROW, "Previous page", NamedTextColor.YELLOW), () -> opener.open(page - 1));
        } else {
            screen.inventory.setItem(45, icon(Material.GRAY_STAINED_GLASS_PANE, "No previous page", NamedTextColor.DARK_GRAY));
        }
        if ((page + 1) * PAGE_SIZE < entries) {
            screen.button(53, icon(Material.ARROW, "Next page", NamedTextColor.YELLOW), () -> opener.open(page + 1));
        } else {
            screen.inventory.setItem(53, icon(Material.GRAY_STAINED_GLASS_PANE, "No next page", NamedTextColor.DARK_GRAY));
        }
    }

    /** Shows "Page x/y" in the bottom row. */
    private static void pageLabel(Screen screen, int page, int entries) {
        int pages = (Math.max(entries, 1) - 1) / PAGE_SIZE + 1;
        screen.inventory.setItem(48, icon(Material.OAK_SIGN, "Page " + (page + 1) + "/" + pages, NamedTextColor.GRAY));
    }

    private static String duration(long millis) {
        long minutes = Math.max(1, millis / 60_000L);
        long days = minutes / 1440, hours = (minutes % 1440) / 60;
        if (days > 0) return days + "d " + hours + "h";
        if (hours > 0) return hours + "h " + (minutes % 60) + "m";
        return minutes + "m";
    }

    private static int clampPage(int page, int entries) {
        return Math.max(0, Math.min(page, (entries - 1) / PAGE_SIZE));
    }

    private static ItemStack head(UUID id, String name, List<Component> lore) {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) item.getItemMeta();
        OfflinePlayer owner = Bukkit.getOfflinePlayer(id);
        meta.setOwningPlayer(owner);
        meta.displayName(line(name, NamedTextColor.YELLOW).decorate(TextDecoration.BOLD));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack icon(Material material, String name, NamedTextColor color, Component... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(line(name, color));
        if (lore.length > 0) meta.lore(List.of(lore));
        item.setItemMeta(meta);
        return item;
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private static void fail(Player player, String message) {
        player.sendMessage(Component.text(message, NamedTextColor.RED));
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
    }
}