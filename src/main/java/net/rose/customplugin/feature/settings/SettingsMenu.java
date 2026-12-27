package net.rose.customplugin.feature.settings;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customplugin.api.cooldown.CooldownBars;
import net.rose.customplugin.feature.combat.CombatListener;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The /settings menu. */
public final class SettingsMenu implements Listener, CommandExecutor {

    private static final int[] SLOTS = {11, 13, 15};
    private static final long ANON_DELAY_MS = 3000L;

    private final PlayerSettings settings;
    private final CooldownBars cooldownBars;
    private final SafeZoneVisibility safeZone;
    private final AnonMode anonMode;
    private final CombatListener combat;
    private final Map<UUID, Long> lastAnonToggle = new HashMap<>();

    public SettingsMenu(PlayerSettings settings, CooldownBars cooldownBars, SafeZoneVisibility safeZone,
                        AnonMode anonMode, CombatListener combat) {
        this.settings = settings;
        this.cooldownBars = cooldownBars;
        this.safeZone = safeZone;
        this.anonMode = anonMode;
        this.combat = combat;
        Bukkit.getOnlinePlayers().forEach(this::applyCooldownSetting);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only players have settings.", NamedTextColor.RED));
            return true;
        }
        Holder holder = new Holder();
        holder.inventory = Bukkit.createInventory(holder, 27, Component.text("Settings"));
        draw(player, holder.inventory);
        player.openInventory(holder.inventory);
        return true;
    }

    private void draw(Player player, Inventory inventory) {
        Setting[] all = Setting.values();
        for (int i = 0; i < all.length; i++) inventory.setItem(SLOTS[i], icon(player, all[i]));
    }

    private ItemStack icon(Player player, Setting setting) {
        boolean on = settings.get(player.getUniqueId(), setting);
        ItemStack item = new ItemStack(on ? Material.LIME_DYE : Material.GRAY_DYE);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(line(setting.title(), NamedTextColor.GOLD));
        List<Component> lore = new ArrayList<>();
        for (String text : setting.description()) lore.add(line(text, NamedTextColor.GRAY));
        lore.add(Component.empty());
        lore.add(line(on ? "ON" : "OFF", on ? NamedTextColor.GREEN : NamedTextColor.RED));
        lore.add(line("Click to toggle", NamedTextColor.YELLOW));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Holder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getClickedInventory() != holder.inventory) return;
        for (int i = 0; i < SLOTS.length; i++) {
            if (SLOTS[i] != event.getSlot()) continue;
            toggle(player, Setting.values()[i]);
            draw(player, holder.inventory);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Holder) event.setCancelled(true);
    }

    private void toggle(Player player, Setting setting) {
        UUID id = player.getUniqueId();
        if (setting == Setting.ANON_MODE) {
            if (combat.isInCombat(player)) {
                player.sendMessage(Component.text("You can't change Anon Mode in combat.", NamedTextColor.RED));
                return;
            }
            long now = System.currentTimeMillis();
            if (now - lastAnonToggle.getOrDefault(id, 0L) < ANON_DELAY_MS) {
                player.sendMessage(Component.text("Wait a moment before changing Anon Mode again.", NamedTextColor.RED));
                return;
            }
            lastAnonToggle.put(id, now);
        }
        boolean value = !settings.get(id, setting);
        settings.set(id, setting, value);
        switch (setting) {
            case SHOW_SAFE_ZONE_PLAYERS -> safeZone.update(player);
            case SHOW_WEAPON_COOLDOWN -> applyCooldownSetting(player);
            case ANON_MODE -> anonMode.setAnon(player, value);
        }
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1f);
    }

    private void applyCooldownSetting(Player player) {
        cooldownBars.setCooldownsShown(player, settings.get(player.getUniqueId(), Setting.SHOW_WEAPON_COOLDOWN));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        applyCooldownSetting(event.getPlayer());
    }

    private static final class Holder implements InventoryHolder {
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
