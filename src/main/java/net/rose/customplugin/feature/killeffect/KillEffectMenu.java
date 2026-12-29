package net.rose.customplugin.feature.killeffect;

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
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The /killeffect menu: click a locked effect to buy it with a Kill Point, click an owned one to equip it, right-click
 * the equipped one to take it off. The title shows the points left.
 */
public final class KillEffectMenu implements Listener {

    /** With a gap between each, a row of the menu holds this many effects. */
    private static final int PER_ROW = 5;
    private static final int MAX_EFFECT_ROWS = 4; // plus a border row above and below

    private static final class Holder implements InventoryHolder {
        private final Map<Integer, KillEffect> effectAt = new HashMap<>();
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final JavaPlugin plugin;
    private final KillEffects effects;

    public KillEffectMenu(JavaPlugin plugin, KillEffects effects) {
        this.plugin = plugin;
        this.effects = effects;
    }

    void open(Player player) {
        List<KillEffect> all = effects.all();
        List<Integer> slots = slots(Math.min(all.size(), PER_ROW * MAX_EFFECT_ROWS));
        int rows = slots.isEmpty() ? 3 : slots.get(slots.size() - 1) / 9 + 2;

        Holder holder = new Holder();
        holder.inventory = Bukkit.createInventory(holder, rows * 9,
                Component.text("Kill Points: " + effects.pointsLeft(player) + " Left", NamedTextColor.DARK_GRAY));

        ItemStack filler = item(Material.LIGHT_GRAY_STAINED_GLASS_PANE, Component.text(" "), List.of());
        for (int slot = 0; slot < holder.inventory.getSize(); slot++) holder.inventory.setItem(slot, filler);

        KillEffect equipped = effects.active(player);
        for (int i = 0; i < slots.size(); i++) {
            KillEffect effect = all.get(i);
            holder.effectAt.put(slots.get(i), effect);
            holder.inventory.setItem(slots.get(i), icon(player, effect, effect == equipped));
        }
        player.openInventory(holder.inventory);
    }

    /** Where the effects go: spread evenly over as few rows as possible, each row centred. */
    private static List<Integer> slots(int count) {
        List<Integer> slots = new ArrayList<>();
        int rows = (count + PER_ROW - 1) / PER_ROW;
        for (int row = 0; row < rows; row++) {
            int inRow = (count + row) / rows; // the longer rows come last
            int first = (row + 1) * 9 + 4 - (inRow - 1);
            for (int i = 0; i < inRow; i++) slots.add(first + i * 2);
        }
        return slots;
    }

    private ItemStack icon(Player player, KillEffect effect, boolean equipped) {
        List<Component> lore = new ArrayList<>();
        if (!effects.canUse(player, effect)) {
            lore.add(line("Costs 1 Point", NamedTextColor.DARK_PURPLE));
            if (effects.pointsLeft(player) == 0) lore.add(line("No points left", NamedTextColor.RED));
        } else if (equipped) {
            lore.add(line("Equipped", NamedTextColor.GREEN));
            lore.add(line("Right-Click To Unequip", NamedTextColor.DARK_PURPLE));
        } else {
            lore.add(line("Click To Equip", NamedTextColor.DARK_PURPLE));
        }

        ItemStack item = item(material(effect), line(effect.displayName() + " Effect", NamedTextColor.WHITE), lore);
        ItemMeta meta = item.getItemMeta();
        meta.setEnchantmentGlintOverride(equipped);
        // The gravestone has its own model in the weapon pack.
        if (effect.id().equals("gravestone")) meta.setItemModel(new NamespacedKey(plugin, "gravestone"));
        item.setItemMeta(meta);
        return item;
    }

    private static Material material(KillEffect effect) {
        return switch (effect.id()) {
            case "snowman" -> Material.CARVED_PUMPKIN;
            case "soul" -> Material.SOUL_LANTERN;
            case "smite" -> Material.LIGHTNING_ROD;
            case "gravestone" -> Material.STONE;
            case "blackhole" -> Material.ENDER_PEARL;
            case "fireworks" -> Material.FIREWORK_ROCKET;
            case "jackpot" -> Material.GOLD_INGOT;
            case "swords" -> Material.IRON_SWORD;
            case "chickens" -> Material.EGG;
            default -> Material.NETHER_STAR;
        };
    }

    private static ItemStack item(Material material, Component name, List<Component> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(name);
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!holder.inventory.equals(event.getClickedInventory())) return;

        ClickType click = event.getClick();
        if (click != ClickType.LEFT && click != ClickType.RIGHT) return;
        KillEffect effect = holder.effectAt.get(event.getSlot());
        if (effect == null) return;

        // Next tick: the menu is reopened (its title changes), which is not safe inside a click event.
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.getOpenInventory().getTopInventory().getHolder() != holder) return;
            if (click == ClickType.RIGHT) {
                if (effects.active(player) != effect) return;
                effects.choose(player, KillEffects.NONE);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.8f);
            } else if (effects.canUse(player, effect)) {
                effects.choose(player, effect.id());
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
            } else if (effects.buy(player, effect)) {
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
            } else {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                return;
            }
            open(player);
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) event.setCancelled(true);
    }
}
