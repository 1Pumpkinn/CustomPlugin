package net.rose.customplugin.feature.events.advent;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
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
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * /advent: a 6 row chest with one door per day. The doors sit in rows 2 to 5, three on each side of the middle
 * column, which is left free for the artwork (a tree, a star). Days 1 to 12 are the left block, 13 to 24 the right
 * block, as numbered in the background picture. Day 25 is the door at the top of the middle column, above the star. The background is a picture the resource pack draws
 * behind the slots (see docs/ADVENT_CALENDAR.md): the title is one special character in the pack's own font, and
 * that character is the whole picture.
 *
 * <p>Door slots are empty until the door is opened, then they show the reward the player got. Clicking a door's slot
 * claims it if it is today's door; otherwise it only plays a sound.
 */
public final class AdventMenu implements Listener {

    private static final int ROWS = 6;

    private static final Key FONT = Key.key("customplugin", "advent_calendar");

    /** U+E001 moves the text 8 pixels left (to the edge of the chest), U+E000 is the 176x222 background. See the font json. */
    private static final String BACKGROUND = "\uE001\uE000";

    private final AdventCalendar calendar;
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
        // White, because a font picture is tinted by the text colour and the default title colour is dark grey.
        this.title = Component.text(BACKGROUND, NamedTextColor.WHITE).font(FONT);
    }

    public void open(Player player) {
        Holder holder = new Holder(this);
        holder.inventory = Bukkit.createInventory(holder, ROWS * 9, title);
        populate(holder, player);
        player.openInventory(holder.inventory);
    }

    /**
     * The slot of a day's door, in the order the background art numbers them: the left block holds days 1 to 12 (three
     * doors a row, four rows), the right block days 13 to 24 the same way, and the middle column is left free.
     */
    static int slotOf(int day) {
        if (day == 25) return 4;
        int index = day - 1;
        boolean right = index >= 12;
        int inBlock = index % 12;
        int row = 1 + inBlock / 3;
        int column = inBlock % 3;
        return row * 9 + (right ? 5 : 1) + column;
    }

    private void populate(Holder holder, Player player) {
        // Only doors the player has already opened hold an item (the reward they got). Every other slot stays empty:
        // the doors are drawn by the resource pack background, and a click on an empty slot still tells us the door.
        Inventory inventory = holder.inventory;
        inventory.clear();
        holder.dayAt.clear();
        for (int day = 1; day <= AdventCalendar.DAYS; day++) {
            int slot = slotOf(day);
            holder.dayAt.put(slot, day);

            AdventCalendar.Reward reward = calendar.reward(day);
            if (reward != null && calendar.isClaimed(player, day)) {
                ItemStack opened = opened(day, reward);
                if (opened != null) inventory.setItem(slot, opened);
            }
        }
    }

    /** A door that has been opened: the reward itself, so the player sees what they got. */
    private ItemStack opened(int day, AdventCalendar.Reward reward) {
        ItemStack item = reward.item().get();
        if (item == null || item.isEmpty()) return null;

        List<Component> lore = new ArrayList<>();
        if (item.lore() != null) lore.addAll(item.lore());
        lore.add(Component.empty());
        lore.add(Component.text("Day " + day + " - opened", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false));
        if (reward.bonus() != null) {
            lore.add(Component.text("Also got: " + reward.bonus().label(), NamedTextColor.GOLD)
                    .decoration(TextDecoration.ITALIC, false));
        }
        item.lore(lore);
        return item;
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
                if (reward.bonus() != null) {
                    player.sendMessage(Component.text("You also got the ", NamedTextColor.GREEN)
                            .append(Component.text(reward.bonus().label(), NamedTextColor.GOLD)));
                }
                populate(holder, player);
            }
            // Can't claim it (not its day yet, a missed day, already opened, empty, no room): just a sound.
            case LOCKED, MISSED, ALREADY_OPENED, NO_REWARD, INVENTORY_FULL -> deny(player);
        }
    }

    private static void deny(Player player) {
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
    }
}
