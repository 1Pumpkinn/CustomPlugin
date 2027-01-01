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
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The /killeffect menu: click a locked effect to buy it with a Kill Point, click an owned one to equip it, right-click
 * the equipped one (or the button at the bottom) to take it off.
 */
public final class KillEffectMenu implements Listener {

    /** With a gap between each, a row of the menu holds this many effects. */
    private static final int PER_ROW = 5;
    private static final int MAX_EFFECT_ROWS = 4; // plus the header and button rows
    private static final int HEADER_SLOT = 4;

    private static final class Holder implements InventoryHolder {
        private final Map<Integer, KillEffect> effectAt = new HashMap<>();
        private int unequipSlot = -1;
        private int closeSlot = -1;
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
        int shown = Math.min(all.size(), PER_ROW * MAX_EFFECT_ROWS);
        int effectRows = (shown + PER_ROW - 1) / PER_ROW;
        int rows = Math.min(6, effectRows + 4);
        int offset = effectRows <= 2 ? 9 : 0; // a gap under the header when there is room

        Holder holder = new Holder();
        holder.inventory = Bukkit.createInventory(holder, rows * 9,
                Component.text("Kill Effects", NamedTextColor.DARK_GRAY));

        ItemStack filler = pane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack accent = pane(Material.PURPLE_STAINED_GLASS_PANE);
        for (int slot = 0; slot < rows * 9; slot++) {
            boolean edge = slot < 9 || slot >= (rows - 1) * 9;
            int column = slot % 9;
            holder.inventory.setItem(slot, edge && (column < 2 || column > 6) ? accent : filler);
        }

        KillEffect equipped = effects.active(player);
        holder.inventory.setItem(HEADER_SLOT, header(player, equipped));
        List<Integer> slots = slots(shown);
        for (int i = 0; i < slots.size(); i++) {
            KillEffect effect = all.get(i);
            int slot = slots.get(i) + offset;
            holder.effectAt.put(slot, effect);
            holder.inventory.setItem(slot, icon(player, effect, effect == equipped));
        }

        int bottom = (rows - 1) * 9;
        if (equipped != null) {
            holder.unequipSlot = bottom + 3;
            holder.inventory.setItem(holder.unequipSlot, item(Material.MILK_BUCKET,
                    title("Unequip", NamedTextColor.YELLOW),
                    List.of(line("Take off " + equipped.displayName(), NamedTextColor.GRAY))));
        }
        holder.closeSlot = bottom + (equipped != null ? 5 : 4);
        holder.inventory.setItem(holder.closeSlot,
                item(Material.BARRIER, title("Close", NamedTextColor.RED), List.of()));
        player.openInventory(holder.inventory);
    }

    /** The player's head with their points, equipped effect and how many effects they have. */
    private ItemStack header(Player player, KillEffect equipped) {
        ItemStack item = item(Material.PLAYER_HEAD, title("Your Kill Effects", NamedTextColor.LIGHT_PURPLE), List.of(
                Component.empty(),
                stat("Kill Points", String.valueOf(effects.pointsLeft(player))),
                stat("Unlocked", effects.available(player).size() + "/" + effects.all().size()),
                stat("Equipped", equipped == null ? "None" : equipped.displayName()),
                Component.empty(),
                line("Plays where your victims die", NamedTextColor.DARK_GRAY)));
        SkullMeta meta = (SkullMeta) item.getItemMeta();
        meta.setOwningPlayer(player);
        item.setItemMeta(meta);
        return item;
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
        boolean owned = effects.canUse(player, effect);
        List<Component> lore = new ArrayList<>();
        lore.add(Component.empty());
        for (String text : description(effect)) lore.add(line(text, NamedTextColor.GRAY));
        lore.add(Component.empty());

        NamedTextColor nameColor;
        if (equipped) {
            nameColor = NamedTextColor.GREEN;
            lore.add(line("✔ Equipped", NamedTextColor.GREEN));
            lore.add(line("▶ Right-click to unequip", NamedTextColor.YELLOW));
        } else if (owned) {
            nameColor = NamedTextColor.LIGHT_PURPLE;
            lore.add(line("▶ Click to equip", NamedTextColor.YELLOW));
        } else {
            nameColor = NamedTextColor.RED;
            lore.add(line("✘ Locked", NamedTextColor.RED));
            lore.add(effects.pointsLeft(player) > 0
                    ? line("▶ Click to unlock for 1 Kill Point", NamedTextColor.YELLOW)
                    : line("Costs 1 Kill Point, you have none", NamedTextColor.DARK_GRAY));
        }

        ItemStack item = item(material(effect), title(effect.displayName(), nameColor), lore);
        ItemMeta meta = item.getItemMeta();
        meta.setEnchantmentGlintOverride(equipped);
        // The gravestone has its own model in the weapon pack.
        if (effect.id().equals("gravestone")) meta.setItemModel(new NamespacedKey(plugin, "gravestone"));
        item.setItemMeta(meta);
        return item;
    }

    private static List<String> description(KillEffect effect) {
        return switch (effect.id()) {
            case "snowman" -> List.of("A festive snowman pops up", "with snowflakes and bells");
            case "soul" -> List.of("A burst of soul fire as", "souls spiral into the sky");
            case "smite" -> List.of("Three harmless lightning", "strikes hit the spot");
            case "gravestone" -> List.of("A gravestone with their", "name rises from the ground");
            case "blackhole" -> List.of("A dark core pulls everything", "in, then collapses");
            case "fireworks" -> List.of("Colourful bursts go off", "above the spot");
            case "jackpot" -> List.of("A fountain of gold", "erupts from the body");
            case "swords" -> List.of("A ring of swords drops and", "sticks into the ground");
            case "chickens" -> List.of("A burst of baby chickens", "and feathers");
            default -> List.of();
        };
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

    private static ItemStack pane(Material material) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setHideTooltip(true);
        item.setItemMeta(meta);
        return item;
    }

    private static Component title(String text, NamedTextColor color) {
        return line(text, color).decorate(TextDecoration.BOLD);
    }

    private static Component stat(String label, String value) {
        return line(label + ": ", NamedTextColor.GRAY).append(Component.text(value, NamedTextColor.WHITE));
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
        int slot = event.getSlot();
        KillEffect effect = holder.effectAt.get(slot);
        boolean unequip = slot == holder.unequipSlot;
        boolean close = slot == holder.closeSlot;
        if (effect == null && !unequip && !close) return;

        // Next tick: the menu is reopened (its title changes), which is not safe inside a click event.
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.getOpenInventory().getTopInventory().getHolder() != holder) return;
            if (close) {
                player.closeInventory();
                return;
            }
            if (unequip || click == ClickType.RIGHT) {
                if (!unequip && effects.active(player) != effect) return;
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
