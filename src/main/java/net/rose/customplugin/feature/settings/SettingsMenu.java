package net.rose.customplugin.feature.settings;

import com.destroystokyo.paper.profile.PlayerProfile;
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
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The /settings menu. */
public final class SettingsMenu implements Listener, CommandExecutor {

    private static final int[] SLOTS = {11, 13, 15};
    private static final int[] STAFF_SLOTS = {10, 12, 14, 16};
    private static final long ANON_DELAY_MS = 3000L;
    /** Whose head is the Anon Mode icon. */
    private static final String ANON_HEAD_OWNER = "Consummated";

    private final PlayerSettings settings;
    private final CooldownBars cooldownBars;
    private final SafeZoneVisibility safeZone;
    private final AnonMode anonMode;
    private final CombatListener combat;
    private final Map<UUID, Long> lastAnonToggle = new HashMap<>();
    /** The Anon Mode head with its skin, null until Mojang has answered. Set off the main thread. */
    private volatile PlayerProfile anonHead;

    public SettingsMenu(PlayerSettings settings, CooldownBars cooldownBars, SafeZoneVisibility safeZone,
                        AnonMode anonMode, CombatListener combat) {
        this.settings = settings;
        this.cooldownBars = cooldownBars;
        this.safeZone = safeZone;
        this.anonMode = anonMode;
        this.combat = combat;
        Bukkit.getOnlinePlayers().forEach(this::applyCooldownSetting);
        loadAnonHead();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only players have settings.", NamedTextColor.RED));
            return true;
        }
        if (anonHead == null) loadAnonHead(); // the first try failed or is still running
        Holder holder = new Holder();
        holder.inventory = Bukkit.createInventory(holder, 27, Component.text("Settings"));
        draw(player, holder.inventory);
        player.openInventory(holder.inventory);
        return true;
    }

    private void draw(Player player, Inventory inventory) {
        inventory.clear(); // the layout changes if the staff permission does
        int[] slots = slots(player);
        for (int i = 0; i < slots.length; i++) inventory.setItem(slots[i], icon(player, Setting.values()[i]));
    }

    /** One slot per setting the player may see; the staff setting is last. */
    private int[] slots(Player player) {
        return player.hasPermission(AnonMode.BYPASS) ? STAFF_SLOTS : SLOTS;
    }

    private ItemStack icon(Player player, Setting setting) {
        boolean on = settings.get(player.getUniqueId(), setting);
        ItemStack item = new ItemStack(switch (setting) {
            case SHOW_SAFE_ZONE_PLAYERS, ANON_MODE -> Material.PLAYER_HEAD;
            case SHOW_WEAPON_COOLDOWN -> Material.CLOCK;
            case ANON_REVEAL -> Material.SPYGLASS;
        });
        ItemMeta meta = item.getItemMeta();
        PlayerProfile head = anonHead;
        if (setting == Setting.ANON_MODE && head != null && meta instanceof SkullMeta skull) skull.setPlayerProfile(head);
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

    /** Looks the skin up by name without holding up the server. */
    private void loadAnonHead() {
        Bukkit.createProfile(ANON_HEAD_OWNER).update().thenAccept(profile -> {
            if (profile.hasTextures()) anonHead = profile;
        });
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Holder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getClickedInventory() != holder.inventory) return;
        int[] slots = slots(player);
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] != event.getSlot()) continue;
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
            case ANON_REVEAL -> anonMode.refreshViewer(player);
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
