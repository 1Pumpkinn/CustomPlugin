package net.rose.customplugin.feature.bank;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customplugin.feature.combat.CombatListener;
import org.bukkit.Bukkit;
import org.bukkit.Material;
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
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The bank menu: a main screen with balance, deposit and withdraw buttons, and one screen for each of them. */
public final class BankMenu implements Listener {

    private static final int SIZE = 27;
    private static final int BACK_SLOT = 22;
    private static final int[] AMOUNT_SLOTS = {10, 12, 14, 16};
    private static final int[] AMOUNTS = {1, 16, 64, Integer.MAX_VALUE};

    private enum Screen { MAIN, BALANCE, DEPOSIT, WITHDRAW }

    private static final class Holder implements InventoryHolder {
        private final Map<Integer, Runnable> buttons = new HashMap<>();
        private Inventory inventory;
        private Screen screen = Screen.MAIN;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final JavaPlugin plugin;
    private final Bank bank;
    private final CombatListener combat;

    public BankMenu(JavaPlugin plugin, Bank bank, CombatListener combat) {
        this.plugin = plugin;
        this.bank = bank;
        this.combat = combat;
    }

    public void open(Player player) {
        if (refuseInCombat(player)) return;
        Holder holder = new Holder();
        holder.inventory = Bukkit.createInventory(holder, SIZE,
                Component.text("Kill Token Bank", NamedTextColor.DARK_GRAY));
        populate(holder, player);
        player.openInventory(holder.inventory);
    }

    /** NPC commands skip the combat command block, so the bank checks for itself. */
    private boolean refuseInCombat(Player player) {
        if (!combat.isInCombat(player)) return false;
        player.sendMessage(Component.text("You can't use the bank while in combat.", NamedTextColor.RED));
        return true;
    }

    private void populate(Holder holder, Player player) {
        holder.buttons.clear();
        ItemStack filler = item(Material.BLACK_STAINED_GLASS_PANE, Component.text(" "));
        for (int slot = 0; slot < SIZE; slot++) holder.inventory.setItem(slot, filler);

        switch (holder.screen) {
            case MAIN -> {
                button(holder, 11, item(Material.HOPPER, line("Deposit", NamedTextColor.GREEN),
                        line("Put kill tokens in the bank", NamedTextColor.GRAY)), () -> show(holder, player, Screen.DEPOSIT));
                button(holder, 13, item(Material.GOLD_INGOT, line("View Balance", NamedTextColor.GOLD),
                        line("See how much you have saved", NamedTextColor.GRAY)), () -> show(holder, player, Screen.BALANCE));
                button(holder, 15, item(Material.DISPENSER, line("Withdraw", NamedTextColor.YELLOW),
                        line("Take kill tokens out of the bank", NamedTextColor.GRAY)), () -> show(holder, player, Screen.WITHDRAW));
            }
            case BALANCE -> {
                long banked = bank.balance(player);
                int carried = bank.carried(player);
                holder.inventory.setItem(11, stat(Material.CHEST, "In your bank", banked));
                holder.inventory.setItem(13, stat(Material.RED_DYE, "In your inventory", carried));
                long total = carried > Long.MAX_VALUE - banked ? Long.MAX_VALUE : banked + carried;
                holder.inventory.setItem(15, stat(Material.GOLD_BLOCK, "Total", total));
                backButton(holder, player);
            }
            case DEPOSIT, WITHDRAW -> {
                boolean depositing = holder.screen == Screen.DEPOSIT;
                for (int i = 0; i < AMOUNTS.length; i++) {
                    int amount = AMOUNTS[i];
                    String name = (depositing ? "Deposit " : "Withdraw ")
                            + (amount == Integer.MAX_VALUE ? (depositing ? "All" : "Max") : String.valueOf(amount));
                    ItemStack icon = item(depositing ? Material.LIME_DYE : Material.ORANGE_DYE,
                            line(name, depositing ? NamedTextColor.GREEN : NamedTextColor.YELLOW),
                            line("In your bank: " + bank.balance(player), NamedTextColor.GRAY),
                            line("In your inventory: " + bank.carried(player), NamedTextColor.GRAY));
                    button(holder, AMOUNT_SLOTS[i], icon, () -> move(holder, player, depositing, amount));
                }
                backButton(holder, player);
            }
        }
    }

    private void move(Holder holder, Player player, boolean depositing, int amount) {
        int moved = depositing ? bank.deposit(player, amount) : bank.withdraw(player, amount);
        if (moved == 0) {
            String reason = depositing ? "You have no kill tokens to deposit"
                    : bank.balance(player) == 0 ? "Your bank is empty" : "Your inventory is full";
            player.sendActionBar(Component.text(reason, NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            return;
        }
        String done = (depositing ? "Deposited " : "Withdrew ") + moved + (moved == 1 ? " kill token" : " kill tokens");
        player.sendActionBar(Component.text(done, NamedTextColor.GREEN));
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
        populate(holder, player);
    }

    private void show(Holder holder, Player player, Screen screen) {
        holder.screen = screen;
        populate(holder, player);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
    }

    private void backButton(Holder holder, Player player) {
        button(holder, BACK_SLOT, item(Material.ARROW, line("Back", NamedTextColor.YELLOW)),
                () -> show(holder, player, Screen.MAIN));
    }

    private static void button(Holder holder, int slot, ItemStack icon, Runnable action) {
        holder.inventory.setItem(slot, icon);
        holder.buttons.put(slot, action);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder holder)) return;
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player) || player.isDead()) return;
        if (!holder.inventory.equals(event.getClickedInventory())) return;

        ClickType click = event.getClick();
        if (click != ClickType.LEFT && click != ClickType.RIGHT
                && click != ClickType.SHIFT_LEFT && click != ClickType.SHIFT_RIGHT) return;

        Runnable action = holder.buttons.get(event.getSlot());
        if (action == null) return;
        if (refuseInCombat(player)) {
            plugin.getServer().getScheduler().runTask(plugin, () -> player.closeInventory());
            return;
        }
        action.run();
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) event.setCancelled(true);
    }

    private static ItemStack stat(Material material, String label, long amount) {
        return item(material, line(label, NamedTextColor.GOLD),
                line(amount + (amount == 1 ? " kill token" : " kill tokens"), NamedTextColor.WHITE));
    }

    private static ItemStack item(Material material, Component name, Component... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(name);
        meta.lore(List.of(lore));
        stack.setItemMeta(meta);
        return stack;
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }
}
