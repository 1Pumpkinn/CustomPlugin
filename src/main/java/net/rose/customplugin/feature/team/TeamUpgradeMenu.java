package net.rose.customplugin.feature.team;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customplugin.weapon.killtoken.KillToken;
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

import java.util.ArrayList;
import java.util.List;

/** /team upgrade: more member slots and more vaults, paid in Kill Tokens by whoever clicks. */
public final class TeamUpgradeMenu implements Listener {

    private static final String SLOT_COSTS = "teams.slot-upgrade-costs";
    private static final String VAULT_COSTS = "teams.vault-upgrade-costs";
    private static final int SLOTS_BUTTON = 11;
    private static final int VAULT_BUTTON = 15;

    private static final class Screen implements InventoryHolder {
        private final Team team;
        private Inventory inventory;
        /** The levels shown, so a click on an out of date menu never buys something else. */
        private int slotLevel;
        private int vaultLevel;

        private Screen(Team team) {
            this.team = team;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final TeamManager teams;
    private final KillToken killToken;

    public TeamUpgradeMenu(TeamManager teams, KillToken killToken) {
        this.teams = teams;
        this.killToken = killToken;
    }

    void open(Player player, Team team) {
        Screen screen = new Screen(team);
        screen.inventory = Bukkit.createInventory(screen, 27, Component.text("Team upgrades", NamedTextColor.DARK_GRAY));
        render(screen);
        player.openInventory(screen.inventory);
    }

    private void render(Screen screen) {
        Team team = screen.team;
        screen.slotLevel = team.slotLevel;
        screen.vaultLevel = team.vaultLevel;
        screen.inventory.setItem(SLOTS_BUTTON, button(Material.PLAYER_HEAD, "More member slots",
                "Slots: " + team.members.size() + "/" + teams.slots(team), teams.nextCost(SLOT_COSTS, team.slotLevel)));
        screen.inventory.setItem(VAULT_BUTTON, button(Material.ENDER_CHEST,
                team.vaultLevel == 0 ? "Unlock team vault" : "Another team vault",
                "Vaults: " + team.vaultLevel, teams.nextCost(VAULT_COSTS, team.vaultLevel)));
    }

    private static ItemStack button(Material material, String name, String status, int cost) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(line(name, NamedTextColor.GOLD));
        List<Component> lore = new ArrayList<>();
        lore.add(line(status, NamedTextColor.GRAY));
        lore.add(cost < 0 ? line("Fully upgraded", NamedTextColor.GREEN)
                : line("Click to buy for " + cost + " Kill Tokens", NamedTextColor.YELLOW));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Screen screen)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Team team = screen.team;
        if (teams.teamOf(player.getUniqueId()) != team) return;

        boolean slots = event.getRawSlot() == SLOTS_BUTTON;
        if (!slots && event.getRawSlot() != VAULT_BUTTON) return;
        if (screen.slotLevel != team.slotLevel || screen.vaultLevel != team.vaultLevel) {
            render(screen); // a teammate bought something while this was open
            return;
        }
        int cost = teams.nextCost(slots ? SLOT_COSTS : VAULT_COSTS, slots ? team.slotLevel : team.vaultLevel);
        if (cost < 0) return;
        if (!killToken.take(player.getInventory(), cost)) {
            player.sendMessage(Component.text("You need " + cost + " Kill Tokens in your inventory.", NamedTextColor.RED));
            return;
        }
        if (slots) team.slotLevel++;
        else team.vaultLevel++;
        teams.saveNow(team);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
        teams.broadcast(team, Component.text(player.getName() + " bought a team upgrade: "
                + (slots ? teams.slots(team) + " member slots." : team.vaultLevel + " vault(s)."), NamedTextColor.GREEN));
        render(screen);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Screen) event.setCancelled(true);
    }
}
