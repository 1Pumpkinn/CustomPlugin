package net.rose.customPlugin.crate.editor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.crate.Crate;
import net.rose.customPlugin.crate.CrateReward;
import net.rose.customPlugin.util.ColorText;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The rewards of a crate. Add one by clicking an item in your own inventory (or dropping the item you hold on the
 * screen); the item keeps its name, enchants and custom data. Click a reward to change its weight.
 */
final class RewardsMenu extends Menu {

    private static final int PAGE_SIZE = 45;

    private final Crate crate;
    private int page;

    RewardsMenu(CrateEditor editor, Player player, Crate crate, int page) {
        super(editor, player, 54, Component.text("Rewards: ", NamedTextColor.DARK_GRAY).append(ColorText.parse(crate.name())));
        this.crate = crate;
        this.page = page;
    }

    @Override
    protected void render() {
        List<CrateReward> rewards = crate.rewards();
        int pages = Math.max(1, (rewards.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        page = Math.max(0, Math.min(page, pages - 1));

        for (int slot = 0; slot < PAGE_SIZE; slot++) {
            int index = page * PAGE_SIZE + slot;
            if (index >= rewards.size()) break;
            set(slot, shown(rewards.get(index)), e -> click(e, index));
        }

        fill(PAGE_SIZE, 54, filler());
        if (page > 0) set(45, icon(Material.ARROW, "Previous page", NamedTextColor.YELLOW), e -> {
            page--;
            refresh();
        });
        if (page < pages - 1) set(53, icon(Material.ARROW, "Next page", NamedTextColor.YELLOW), e -> {
            page++;
            refresh();
        });
        set(47, icon(Material.WRITABLE_BOOK, line("How this works", NamedTextColor.GOLD), List.of(
                line("Add: click an item in your inventory,", NamedTextColor.GRAY),
                line("or drop the item you hold on this screen.", NamedTextColor.GRAY),
                Component.empty(),
                line("On a reward:", NamedTextColor.GRAY),
                line("Left/right-click: weight +1 / -1", NamedTextColor.GRAY),
                line("Shift-click: +10 / -10", NamedTextColor.GRAY),
                line("Middle-click: type an exact weight", NamedTextColor.GRAY),
                line("Q (drop key): remove it", NamedTextColor.GRAY))));
        set(49, icon(Material.ARROW, "Back", NamedTextColor.YELLOW), e -> new CrateMenu(editor, player, crate).open());
    }

    private ItemStack shown(CrateReward reward) {
        ItemStack item = reward.item();
        ItemMeta meta = item.getItemMeta();
        List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
        lore.add(Component.empty());
        lore.add(line("Weight: " + trim(reward.weight()) + " (" + String.format(Locale.ROOT, "%.2f", crate.chancePercent(reward)) + "%)",
                NamedTextColor.YELLOW));
        lore.add(line("Click to change, Q to remove", NamedTextColor.DARK_GRAY));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private void click(InventoryClickEvent event, int index) {
        if (!event.getCursor().isEmpty()) {
            add(event.getCursor());
            return;
        }
        CrateReward reward = crate.rewards().get(index);
        switch (event.getClick()) {
            case LEFT -> change(index, reward, 1);
            case SHIFT_LEFT -> change(index, reward, 10);
            case RIGHT -> change(index, reward, -1);
            case SHIFT_RIGHT -> change(index, reward, -10);
            case MIDDLE -> editor.prompts().ask(player, "Type the new weight for this reward (a number above 0).", answer -> {
                try {
                    double weight = Double.parseDouble(answer);
                    if (weight > 0 && Double.isFinite(weight) && index < crate.rewards().size()) {
                        crate.rewards().set(index, crate.rewards().get(index).withWeight(weight));
                        editor.crates().save();
                    } else {
                        player.sendMessage(Component.text("That is not a weight above 0.", NamedTextColor.RED));
                    }
                } catch (NumberFormatException e) {
                    player.sendMessage(Component.text("That is not a number.", NamedTextColor.RED));
                }
                open();
            }, this::open);
            case DROP, CONTROL_DROP -> {
                crate.rewards().remove(index);
                editor.crates().save();
                refresh();
            }
            default -> {
            }
        }
    }

    private void change(int index, CrateReward reward, double delta) {
        crate.rewards().set(index, reward.withWeight(Math.max(0.01, reward.weight() + delta)));
        editor.crates().save();
        refresh();
    }

    private void add(ItemStack item) {
        if (item == null || item.isEmpty()) return;
        crate.rewards().add(new CrateReward(item, 1.0));
        editor.crates().save();
        page = Integer.MAX_VALUE; // jump to the page the new reward is on
        refresh();
    }

    @Override
    protected void onEmptyTop(InventoryClickEvent event) {
        add(event.getCursor());
    }

    @Override
    protected void onBottom(InventoryClickEvent event) {
        add(event.getCurrentItem());
    }
}
