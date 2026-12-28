package net.rose.customplugin.feature.team;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Set;

/** /team permissions: the leader picks a rank, then switches its permissions on and off. */
public final class TeamPermissionsMenu implements Listener {

    private static final int BACK = 22;
    private static final Team.Role[] RANKS = {Team.Role.MEMBER, Team.Role.KNIGHT, Team.Role.NOBLE, Team.Role.CO_LEADER};
    private static final int[] RANK_SLOTS = {10, 12, 14, 16};
    private static final Material[] RANK_ICONS = {
            Material.LEATHER_HELMET, Material.IRON_HELMET, Material.GOLDEN_HELMET, Material.DIAMOND_HELMET};

    private static final class Screen implements InventoryHolder {
        private final Team team;
        private Inventory inventory;
        /** Null while picking a rank. */
        private Team.Role role;

        private Screen(Team team) {
            this.team = team;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final TeamManager teams;

    public TeamPermissionsMenu(TeamManager teams) {
        this.teams = teams;
    }

    void open(Player player, Team team) {
        Screen screen = new Screen(team);
        screen.inventory = Bukkit.createInventory(screen, 27, Component.text("Team permissions", NamedTextColor.DARK_GRAY));
        render(screen);
        player.openInventory(screen.inventory);
    }

    private void render(Screen screen) {
        screen.inventory.clear();
        if (screen.role == null) {
            for (int i = 0; i < RANKS.length; i++) {
                screen.inventory.setItem(RANK_SLOTS[i], item(RANK_ICONS[i], RANKS[i].label(), NamedTextColor.GOLD,
                        "Click to edit", NamedTextColor.GRAY));
            }
            return;
        }
        Set<TeamPermission> granted = screen.team.permissions.get(screen.role);
        for (TeamPermission permission : TeamPermission.values()) {
            boolean on = granted.contains(permission);
            screen.inventory.setItem(permission.ordinal(), item(permission.icon(), permission.label(),
                    on ? NamedTextColor.GREEN : NamedTextColor.RED,
                    on ? "Allowed - click to deny" : "Denied - click to allow", NamedTextColor.GRAY));
        }
        screen.inventory.setItem(BACK, item(Material.ARROW, "Back", NamedTextColor.YELLOW,
                "Editing: " + screen.role.label(), NamedTextColor.GRAY));
    }

    private static ItemStack item(Material material, String name, NamedTextColor color, String lore,
                                  NamedTextColor loreColor) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Component.text(name, color).decoration(TextDecoration.ITALIC, false));
        meta.lore(java.util.List.of(Component.text(lore, loreColor).decoration(TextDecoration.ITALIC, false)));
        meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ATTRIBUTES);
        stack.setItemMeta(meta);
        return stack;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Screen screen)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        // Checked on every click: leadership may have been transferred while this was open.
        if (screen.team.role(player.getUniqueId()) != Team.Role.LEADER) return;
        int slot = event.getRawSlot();
        if (screen.role == null) {
            for (int i = 0; i < RANKS.length; i++) {
                if (slot == RANK_SLOTS[i]) screen.role = RANKS[i];
            }
            if (screen.role == null) return;
        } else if (slot == BACK) {
            screen.role = null;
        } else if (slot >= 0 && slot < TeamPermission.values().length) {
            TeamPermission permission = TeamPermission.values()[slot];
            Set<TeamPermission> granted = screen.team.permissions.get(screen.role);
            if (!granted.remove(permission)) granted.add(permission);
            teams.closeForbiddenVaults(screen.team);
            teams.saveNow(screen.team);
        } else {
            return;
        }
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f);
        render(screen);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Screen) event.setCancelled(true);
    }
}
