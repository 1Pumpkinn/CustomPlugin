package net.rose.customPlugin.advent;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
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

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * /advent: a 6 row chest with one door per day. The doors sit in rows 2 to 5, three on each side of the middle
 * column, which is left free for the artwork (a tree, a star). The background is a picture the resource pack draws
 * behind the slots (see docs/ADVENT_CALENDAR.md): the title is one special character in the pack's own font, and
 * that character is the whole picture.
 *
 * <p>A door is one of: closed (not its day yet), ready (open it with a click) or opened (shows its reward). The
 * stack size of a closed or ready door is its day number, so the number shows in the corner of the slot even with
 * no texture at all.
 */
public final class AdventMenu implements Listener {

    private static final int ROWS = 6;
    private static final int INFO_SLOT = 4;
    private static final int DOORS_PER_ROW = 6;

    private static final Key FONT = Key.key("customplugin", "advent_calendar");

    /** U+E001 moves the text 8 pixels left (to the edge of the chest), U+E000 is the 176x222 background. See the font json. */
    private static final String BACKGROUND = "\uE001\uE000";

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);

    private final AdventCalendar calendar;
    private final NamespacedKey readyModel;
    private final NamespacedKey closedModel;
    private final Component title;

    private static final class Holder implements InventoryHolder {
        private final AdventMenu owner;
        private Inventory inventory;
        private final Map<Integer, Integer> dayAt = new HashMap<>();

        private Holder(AdventMenu owner) {
            this.owner = owner;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    public AdventMenu(JavaPlugin plugin, AdventCalendar calendar) {
        this.calendar = calendar;
        this.readyModel = new NamespacedKey(plugin, "advent_door_ready");
        this.closedModel = new NamespacedKey(plugin, "advent_door_closed");
        // White, because a font picture is tinted by the text colour and the default title colour is dark grey.
        this.title = Component.text(BACKGROUND, NamedTextColor.WHITE).font(FONT);
    }

    public void open(Player player) {
        Holder holder = new Holder(this);
        holder.inventory = Bukkit.createInventory(holder, ROWS * 9, title);
        populate(holder, player);
        player.openInventory(holder.inventory);
    }

    /** The slot of a day's door: rows 2 to 5, columns 2 to 4 and 6 to 8 (the middle column is left free). */
    static int slotOf(int day) {
        int index = day - 1;
        int row = 1 + index / DOORS_PER_ROW;
        int column = index % DOORS_PER_ROW;
        return row * 9 + (column < 3 ? 1 + column : 2 + column);
    }

    private void populate(Holder holder, Player player) {
        Inventory inventory = holder.inventory;
        inventory.clear();
        holder.dayAt.clear();
        for (int day = 1; day <= AdventCalendar.DAYS; day++) {
            int slot = slotOf(day);
            holder.dayAt.put(slot, day);
            inventory.setItem(slot, door(player, day));
        }
        inventory.setItem(INFO_SLOT, info(player));
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder holder) || holder.owner != this) return;
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!holder.inventory.equals(event.getClickedInventory())) return;

        ClickType click = event.getClick();
        if (click != ClickType.LEFT && click != ClickType.RIGHT
                && click != ClickType.SHIFT_LEFT && click != ClickType.SHIFT_RIGHT) return;

        Integer day = holder.dayAt.get(event.getSlot());
        if (day != null) openDoor(player, holder, day);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder holder && holder.owner == this) {
            event.setCancelled(true);
        }
    }

    private void openDoor(Player player, Holder holder, int day) {
        switch (calendar.claim(player, day)) {
            case OPENED -> {
                AdventCalendar.Reward reward = calendar.reward(day);
                player.playSound(player.getLocation(), Sound.BLOCK_WOODEN_DOOR_OPEN, 1f, 1.2f);
                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
                player.sendMessage(Component.text("You opened day " + day + " and got ", NamedTextColor.GREEN)
                        .append(Component.text(reward.label(), NamedTextColor.WHITE)));
                populate(holder, player);
            }
            case LOCKED -> deny(player, "Day " + day + " opens on " + calendar.openDate(day).format(DATE));
            case ALREADY_OPENED -> deny(player, "You already opened day " + day);
            case NO_REWARD -> deny(player, "There is nothing behind this door yet");
            case INVENTORY_FULL -> deny(player, "Your inventory is full");
        }
    }

    private static void deny(Player player, String message) {
        player.sendActionBar(Component.text(message, NamedTextColor.RED));
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
    }

    private ItemStack door(Player player, int day) {
        AdventCalendar.Reward reward = calendar.reward(day);
        boolean unlocked = calendar.isUnlocked(day);

        if (reward != null && unlocked && calendar.isClaimed(player, day)) {
            ItemStack opened = opened(day, reward);
            if (opened != null) return opened;
        }
        if (reward != null && unlocked) return ready(day);
        return closed(day, unlocked);
    }

    /** A door that has opened: the reward itself, so the player sees what they got. */
    private ItemStack opened(int day, AdventCalendar.Reward reward) {
        ItemStack item = reward.item().get();
        if (item == null || item.isEmpty()) return null;

        List<Component> lore = new ArrayList<>();
        if (item.lore() != null) lore.addAll(item.lore());
        lore.add(Component.empty());
        lore.add(line("Day " + day + " - opened", NamedTextColor.GREEN));
        item.lore(lore);
        return item;
    }

    private ItemStack ready(int day) {
        ItemStack item = new ItemStack(Material.PAPER, day);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(readyModel);
        meta.displayName(line("Day " + day, NamedTextColor.GOLD));
        meta.lore(List.of(
                line("Ready to open", NamedTextColor.GREEN),
                line("Click to open", NamedTextColor.YELLOW)));
        meta.setEnchantmentGlintOverride(true);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack closed(int day, boolean unlocked) {
        ItemStack item = new ItemStack(Material.PAPER, day);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(closedModel);
        meta.displayName(line("Day " + day, NamedTextColor.GRAY));
        meta.lore(List.of(unlocked
                ? line("Nothing behind this door yet", NamedTextColor.DARK_GRAY)
                : line("Opens on " + calendar.openDate(day).format(DATE), NamedTextColor.DARK_GRAY)));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack info(Player player) {
        ItemStack item = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(line("Advent Calendar", NamedTextColor.RED));

        List<Component> lore = new ArrayList<>();
        lore.add(line("Doors opened: " + calendar.claimedCount(player) + "/" + AdventCalendar.DAYS, NamedTextColor.GREEN));
        Integer next = calendar.nextLockedDay();
        if (next != null) {
            lore.add(line("Next door: day " + next + " on " + calendar.openDate(next).format(DATE), NamedTextColor.GRAY));
        }
        lore.add(line("A new door opens every day", NamedTextColor.GRAY));
        meta.lore(lore);
        meta.setEnchantmentGlintOverride(true);
        item.setItemMeta(meta);
        return item;
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }
}
