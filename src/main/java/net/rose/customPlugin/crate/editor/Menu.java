package net.rose.customPlugin.crate.editor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * One editor screen. A subclass draws itself in {@link #render()} with {@link #set}; clicks on those buttons run
 * the handler given with them. Every click in the screen is cancelled by {@link CrateEditor}, so nothing can be taken
 * out; {@link #refresh()} redraws in place after a change.
 */
abstract class Menu implements InventoryHolder {

    protected final CrateEditor editor;
    protected final Player player;
    private final Inventory inventory;
    private final Map<Integer, Consumer<InventoryClickEvent>> buttons = new HashMap<>();

    Menu(CrateEditor editor, Player player, int size, Component title) {
        this.editor = editor;
        this.player = player;
        this.inventory = Bukkit.createInventory(this, size, title);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    /** Draws the screen: call {@link #set} for every slot. The screen is empty when this is called. */
    protected abstract void render();

    void open() {
        refresh();
        player.openInventory(inventory);
    }

    void refresh() {
        inventory.clear();
        buttons.clear();
        render();
    }

    protected void set(int slot, ItemStack item, Consumer<InventoryClickEvent> onClick) {
        inventory.setItem(slot, item);
        if (onClick != null) buttons.put(slot, onClick);
    }

    protected void set(int slot, ItemStack item) {
        set(slot, item, null);
    }

    protected void fill(int from, int to, ItemStack item) {
        for (int slot = from; slot < to; slot++) inventory.setItem(slot, item);
    }

    /** A click in the screen itself. */
    final void handleTop(InventoryClickEvent event) {
        Consumer<InventoryClickEvent> button = buttons.get(event.getSlot());
        if (button != null) button.accept(event);
        else onEmptyTop(event);
    }

    /** A click on a slot with no button (the cursor item could be dropped here, for example). */
    protected void onEmptyTop(InventoryClickEvent event) {
    }

    /** A click in the player's own inventory below the screen. */
    protected void onBottom(InventoryClickEvent event) {
    }

    // ---- item helpers -----------------------------------------------------------------------------------------------

    static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    static ItemStack icon(Material material, Component name, List<Component> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(name);
        if (!lore.isEmpty()) meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    static ItemStack icon(Material material, String name, NamedTextColor color, Component... lore) {
        return icon(material, line(name, color), List.of(lore));
    }

    static ItemStack filler() {
        return icon(Material.BLACK_STAINED_GLASS_PANE, line(" ", NamedTextColor.BLACK), List.of());
    }

    static String trim(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format(java.util.Locale.ROOT, "%.2f", value);
    }
}
