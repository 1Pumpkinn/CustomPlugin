package net.rose.customplugin.feature.contracts;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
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
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The daily contracts menu: a chest with one item per contract (what to do, how far along the player is, what it
 * pays) and a clock. Clicking a finished contract claims its reward. Opened by the Contracts NPC (the NPC runs
 * /contracts, see {@link ContractCommand}); it can't be typed.
 */
public final class ContractMenu implements Listener {

    private static final int ROWS = 3;
    private static final int BAR_LENGTH = 20;
    private static final int INFO_SLOT = 22;
    private static final int COLLECT_SLOT = 24;
    /** Where the contracts sit for 1 to 5 of them, in the middle row. */
    private static final int[][] LAYOUT = {
            {},
            {13},
            {11, 15},
            {11, 13, 15},
            {10, 12, 14, 16},
            {10, 11, 13, 15, 16}
    };

    private final JavaPlugin plugin;
    private final ContractManager contracts;

    /** Marks an inventory as this menu. */
    private static final class Holder implements InventoryHolder {
        private final ContractMenu owner;
        private Inventory inventory;

        private Holder(ContractMenu owner) {
            this.owner = owner;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    public ContractMenu(JavaPlugin plugin, ContractManager contracts) {
        this.plugin = plugin;
        this.contracts = contracts;
    }

    public void open(Player player) {
        Holder holder = new Holder(this);
        Inventory inventory = Bukkit.createInventory(holder, ROWS * 9, Component.text("Daily Contracts", NamedTextColor.DARK_GRAY));
        holder.inventory = inventory;
        populate(holder, player);
        player.openInventory(inventory);
    }

    private void populate(Holder holder, Player player) {
        contracts.refresh(player);
        ContractManager.Daily daily = contracts.daily(player);
        Inventory inventory = holder.inventory;

        ItemStack filler = filler();
        for (int slot = 0; slot < inventory.getSize(); slot++) inventory.setItem(slot, filler);

        List<ContractManager.Active> list = daily.contracts();
        int[] slots = LAYOUT[Math.min(list.size(), ContractManager.MAX_PER_DAY)];
        for (int i = 0; i < list.size() && i < slots.length; i++) {
            inventory.setItem(slots[i], icon(list.get(i)));
        }
        inventory.setItem(INFO_SLOT, info(daily));
        int waiting = contracts.waitingCount(player.getUniqueId());
        if (waiting > 0) inventory.setItem(COLLECT_SLOT, collectButton(waiting));
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder holder) || holder.owner != this) return;
        event.setCancelled(true); // nothing can be taken out of, put into or moved around in the menu

        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!holder.inventory.equals(event.getClickedInventory())) return;

        ClickType click = event.getClick();
        if (click != ClickType.LEFT && click != ClickType.RIGHT
                && click != ClickType.SHIFT_LEFT && click != ClickType.SHIFT_RIGHT) return;

        if (event.getSlot() == COLLECT_SLOT) {
            if (contracts.waitingCount(player.getUniqueId()) > 0) collect(player, holder);
            return;
        }

        int count = contracts.daily(player).contracts().size();
        int[] slots = LAYOUT[Math.min(count, ContractManager.MAX_PER_DAY)];
        for (int index = 0; index < slots.length; index++) {
            if (slots[index] == event.getSlot()) {
                claim(player, holder, index);
                return;
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder holder && holder.owner == this) {
            event.setCancelled(true);
        }
    }

    private void claim(Player player, Holder holder, int index) {
        ContractManager.ClaimResult result = contracts.claim(player, index);
        switch (result) {
            case OK -> {
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
                player.sendMessage(Component.text("Contract reward claimed: ", NamedTextColor.GREEN)
                        .append(contracts.lastClaimed()));
                populate(holder, player);
            }
            case OK_WAITING -> {
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
                player.sendMessage(Component.text("Your inventory is full. Make room, then collect your reward "
                        + "from the chest in the contracts menu.", NamedTextColor.YELLOW));
                populate(holder, player);
            }
            case NOT_DONE -> {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.8f);
                populate(holder, player); // progress may have moved
            }
            case ALREADY_CLAIMED -> player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            case NO_REWARD -> {
                player.sendActionBar(Component.text("That reward isn't available right now, tell an admin", NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            }
            case INVALID -> {
            }
        }
    }

    private void collect(Player player, Holder holder) {
        if (contracts.collect(player) > 0) {
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1f);
        } else {
            player.sendMessage(Component.text("Make room in your inventory first.", NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
        }
        populate(holder, player);
    }

    private ItemStack collectButton(int waiting) {
        ItemStack item = new ItemStack(Material.CHEST);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(line("Collect rewards", NamedTextColor.GOLD).decorate(TextDecoration.BOLD));
        meta.lore(List.of(
                line(waiting + " waiting", NamedTextColor.GRAY),
                line("Click to collect what fits", NamedTextColor.GREEN)));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack icon(ContractManager.Active active) {
        ContractType type = active.type();
        boolean done = contracts.isDone(active);
        int target = contracts.target(type);
        long shown = (long) Math.floor(Math.min(active.progress(), target));

        ItemStack item = new ItemStack(type.icon());
        ItemMeta meta = item.getItemMeta();
        NamedTextColor color = active.claimed() ? NamedTextColor.DARK_GRAY : done ? NamedTextColor.GREEN : NamedTextColor.YELLOW;
        meta.displayName(line(type.title(), color).decorate(TextDecoration.BOLD));

        List<Component> lore = new ArrayList<>();
        lore.add(line(contracts.describe(type), NamedTextColor.GRAY));
        lore.add(Component.empty());
        if (target > 1) {
            lore.add(bar(shown, target));
            lore.add(line(String.format(Locale.US, "%,d / %,d", shown, target), NamedTextColor.WHITE));
            lore.add(Component.empty());
        }
        lore.add(line("Reward: ", NamedTextColor.GRAY).append(contracts.rewardLabel(contracts.rewardSpec(type))
                .decoration(TextDecoration.ITALIC, false)));
        for (Component choice : contracts.rewardChoices(contracts.rewardSpec(type))) {
            lore.add(choice.decoration(TextDecoration.ITALIC, false));
        }
        lore.add(Component.empty());
        if (active.claimed()) {
            lore.add(line("Claimed", NamedTextColor.DARK_GRAY));
        } else if (done) {
            lore.add(line("Click to claim your reward", NamedTextColor.GREEN));
        } else {
            lore.add(line("In progress", NamedTextColor.YELLOW));
        }
        meta.lore(lore);
        meta.setEnchantmentGlintOverride(done && !active.claimed());
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack info(ContractManager.Daily daily) {
        long seconds = contracts.secondsUntilReset();
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;

        ItemStack item = new ItemStack(Material.CLOCK);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(line("Daily Contracts", NamedTextColor.GOLD).decorate(TextDecoration.BOLD));
        meta.lore(List.of(
                line("New contracts in " + hours + "h " + minutes + "m", NamedTextColor.GRAY),
                line("Finish a contract to earn its reward", NamedTextColor.GRAY),
                line("Kill streak: " + daily.streak(), NamedTextColor.DARK_GRAY)));
        item.setItemMeta(meta);
        return item;
    }

    private static Component bar(long done, int target) {
        int filled = (int) Math.round(BAR_LENGTH * Math.min(1.0, (double) done / target));
        return Component.text("|".repeat(filled), NamedTextColor.GREEN)
                .append(Component.text("|".repeat(BAR_LENGTH - filled), NamedTextColor.DARK_GRAY))
                .decoration(TextDecoration.ITALIC, false);
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private static ItemStack filler() {
        ItemStack item = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(" "));
        item.setItemMeta(meta);
        return item;
    }
}
