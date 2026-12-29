package net.rose.customplugin.feature.prestige;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customplugin.api.registry.WeaponRegistry;
import net.rose.customplugin.feature.killeffect.KillEffects;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** /prestige: goals and rank up, plus the Prestige Token shop. /prestige set &lt;player&gt; &lt;level&gt; for admins. */
public final class PrestigeMenu implements Listener, CommandExecutor, TabCompleter {

    private static final String ADMIN = "customplugin.prestige.admin";

    private static final class Holder implements InventoryHolder {
        private final Map<Integer, Runnable> actions = new HashMap<>();
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final Prestige prestige;
    private final KillEffects effects;
    private final WeaponRegistry registry;

    public PrestigeMenu(Prestige prestige, KillEffects effects, WeaponRegistry registry) {
        this.prestige = prestige;
        this.effects = effects;
        this.registry = registry;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 3 && args[0].equalsIgnoreCase("set") && sender.hasPermission(ADMIN)) {
            Player target = Bukkit.getPlayerExact(args[1]);
            int level;
            try {
                level = Integer.parseInt(args[2]);
            } catch (NumberFormatException e) {
                level = -1;
            }
            if (target == null || level < 0 || level > prestige.maxLevel()) {
                sender.sendMessage(Component.text("Usage: /prestige set <online player> <0-" + prestige.maxLevel() + ">",
                        NamedTextColor.RED));
                return true;
            }
            prestige.setLevel(target, level);
            sender.sendMessage(Component.text(target.getName() + " is now Prestige " + level, NamedTextColor.GREEN));
            return true;
        }
        if (sender instanceof Player player) openMain(player);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1 && sender.hasPermission(ADMIN)) return List.of("set");
        return args.length == 2 ? null : List.of();
    }

    private void openMain(Player player) {
        PrestigeData data = prestige.data(player);
        List<Prestige.Goal> goals = prestige.goals(player);
        Holder holder = create("Prestige " + data.level);

        List<Component> lore = new ArrayList<>();
        for (Prestige.Goal goal : goals) {
            lore.add(line((goal.done() ? "✔ " : "✘ ") + goal.label() + ": " + Math.min(goal.have(), goal.need())
                    + "/" + goal.need(), goal.done() ? NamedTextColor.GREEN : NamedTextColor.GRAY));
        }
        boolean ready = !goals.isEmpty() && goals.stream().allMatch(Prestige.Goal::done);
        if (goals.isEmpty()) lore.add(line("You are at the highest prestige", NamedTextColor.GOLD));
        else lore.add(line(ready ? "Click to prestige" : "Goals not finished yet",
                ready ? NamedTextColor.YELLOW : NamedTextColor.RED));
        put(holder, 11, Material.NETHER_STAR, goals.isEmpty() ? "Max Prestige" : "Prestige " + (data.level + 1), lore,
                () -> {
                    if (prestige.rankUp(player)) openMain(player);
                });

        List<String> unused = prestige.unusedWeapons(player);
        List<Component> weaponLore = new ArrayList<>();
        unused.forEach(name -> weaponLore.add(line(name, NamedTextColor.GRAY)));
        if (unused.isEmpty()) weaponLore.add(line("All used!", NamedTextColor.GREEN));
        put(holder, 13, Material.IRON_SWORD, "Weapons left to use", weaponLore, () -> { });

        put(holder, 15, Material.EMERALD, "Prestige Shop", List.of(
                line("Prestige Tokens: " + data.tokens, NamedTextColor.GRAY),
                line("Kill Points: " + effects.pointsLeft(player) + " left (/killeffect)", NamedTextColor.GRAY),
                line("Private vaults: " + prestige.vaultCount(player) + " (/pv)", NamedTextColor.GRAY)),
                () -> openShop(player));
        player.openInventory(holder.inventory);
    }

    private void openShop(Player player) {
        PrestigeData data = prestige.data(player);
        Holder holder = create("Prestige Shop");
        ConfigurationSection special = prestige.plugin.getConfig()
                .getConfigurationSection("prestige.special-weapons");
        if (special != null) {
            int slot = 0;
            for (String id : special.getKeys(false)) {
                ItemStack icon = registry.create(id);
                if (icon == null || slot >= 18) continue;
                int cost = special.getInt(id);
                List<Component> lore = new ArrayList<>(icon.lore() == null ? List.of() : icon.lore());
                lore.add(line("Costs " + cost + " Prestige Token(s)", NamedTextColor.YELLOW));
                icon.lore(lore);
                holder.inventory.setItem(slot, icon);
                holder.actions.put(slot++, () -> {
                    if (data.tokens < cost) deny(player, "Not enough Prestige Tokens");
                    else if (player.getInventory().firstEmpty() < 0) deny(player, "Your inventory is full");
                    else {
                        data.tokens -= cost;
                        player.getInventory().addItem(registry.createOrThrow(id));
                        prestige.store.save(data);
                        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
                    }
                });
            }
        }
        put(holder, 22, Material.ARROW, "Back", List.of(line("Prestige Tokens: " + data.tokens, NamedTextColor.GRAY)),
                () -> openMain(player));
        player.openInventory(holder.inventory);
    }

    private Holder create(String title) {
        Holder holder = new Holder();
        holder.inventory = Bukkit.createInventory(holder, 27,
                Component.text(title, NamedTextColor.DARK_GRAY));
        return holder;
    }

    private static void put(Holder holder, int slot, Material material, String name, List<Component> lore,
                            Runnable action) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(line(name, NamedTextColor.GOLD));
        meta.lore(lore);
        item.setItemMeta(meta);
        holder.inventory.setItem(slot, item);
        holder.actions.put(slot, action);
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private static void deny(Player player, String reason) {
        player.sendActionBar(Component.text(reason, NamedTextColor.RED));
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder holder)) return;
        event.setCancelled(true);
        if (!holder.inventory.equals(event.getClickedInventory())) return;
        Runnable action = holder.actions.get(event.getSlot());
        // Next tick: opening another inventory from inside a click event is not safe.
        if (action != null) Bukkit.getScheduler().runTask(prestige.plugin, () -> {
            if (event.getWhoClicked().getOpenInventory().getTopInventory().getHolder() == holder) action.run();
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) event.setCancelled(true);
    }
}
