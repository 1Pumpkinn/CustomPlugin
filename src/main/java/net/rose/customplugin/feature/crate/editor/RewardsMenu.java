package net.rose.customplugin.feature.crate.editor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.feature.crate.Crate;
import net.rose.customplugin.feature.crate.CrateReward;
import net.rose.customplugin.feature.crate.Rarity;
import net.rose.customplugin.util.ColorText;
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
 * screen); the item keeps its name, enchants and custom data. Click a reward to type its chance.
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
                line("Click: type its chance in % (anvil)", NamedTextColor.GRAY),
                line("F (swap hands): change rarity", NamedTextColor.GRAY),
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
        Rarity rarity = crate.rarityOf(reward);
        lore.add(line("Rarity: ", NamedTextColor.GRAY)
                .append(Component.text(rarity.label() + (reward.rarity() == null ? " (auto)" : ""), rarity.color())));
        lore.add(line("Click to set the chance, F for rarity, Q to remove", NamedTextColor.DARK_GRAY));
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
            case LEFT, SHIFT_LEFT, RIGHT, SHIFT_RIGHT, MIDDLE ->
                    editor.anvil().ask(player, "Chance in % (e.g. 0.5 or 2.37)", chanceText(crate.chancePercent(reward)),
                            this::checkChance, answer -> {
                                applyChance(index, parsePercent(answer));
                                open();
                            }, this::open);
            case SWAP_OFFHAND -> {
                crate.rewards().set(index, reward.withRarity(Rarity.cycle(reward.rarity())));
                editor.crates().save();
                refresh();
            }
            case DROP, CONTROL_DROP -> {
                crate.rewards().remove(index);
                editor.crates().save();
                refresh();
            }
            default -> {
            }
        }
    }

    /** What is wrong with the typed chance, or null if it can be used. */
    private String checkChance(String text) {
        if (crate.rewards().size() < 2) return "The only reward is always 100%. Add another first.";
        Double percent = parsePercent(text);
        if (percent == null) return "Type a number between 0 and 100, like 0.5 or 2.37.";
        return null;
    }

    /** The percent typed (a comma or a % sign is fine), or null if it is not above 0 and below 100. */
    private static Double parsePercent(String text) {
        if (text == null) return null;
        String cleaned = text.trim().replace(',', '.');
        if (cleaned.endsWith("%")) cleaned = cleaned.substring(0, cleaned.length() - 1).trim();
        try {
            double value = Double.parseDouble(cleaned);
            return Double.isFinite(value) && value > 0 && value < 100 ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Gives the reward this chance by setting its weight, so the other rewards keep their weights and their chances
     * between each other (they share what is left).
     */
    private void applyChance(int index, Double percent) {
        if (percent == null || index >= crate.rewards().size()) return;
        CrateReward reward = crate.rewards().get(index);
        double others = crate.totalWeight() - reward.weight();
        if (others <= 0) return;
        crate.rewards().set(index, reward.withWeight(percent / (100.0 - percent) * others));
        editor.crates().save();
        player.sendMessage(Component.text("Chance set to " + chanceText(percent) + "%.", NamedTextColor.GREEN));
    }

    private static String chanceText(double percent) {
        String text = String.format(Locale.ROOT, "%.2f", percent);
        return text.contains(".") ? text.replaceAll("0+$", "").replaceAll("\\.$", "") : text;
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
