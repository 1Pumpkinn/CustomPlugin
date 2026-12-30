package net.rose.customplugin.listener;

import net.rose.customplugin.api.registry.WeaponRegistry;
import net.rose.customplugin.feature.fishing.FishingLoot;
import net.rose.customplugin.feature.fishing.LootEntry;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Catches have a small chance of a custom weapon (fishing.weapon-chance-percent), otherwise roll
 * fishing-loot.yml (/fishLootable). Goes straight to the inventory if fishing.direct-to-inventory.
 */
public final class FishingWeaponListener implements Listener {

    private final JavaPlugin plugin;
    private final WeaponRegistry registry;
    private final java.util.function.Predicate<String> allowed;
    private final FishingLoot loot;

    public FishingWeaponListener(JavaPlugin plugin, WeaponRegistry registry, FishingLoot loot,
                                 java.util.function.Predicate<String> allowed) {
        this.plugin = plugin;
        this.registry = registry;
        this.allowed = allowed;
        this.loot = loot;
        plugin.getLogger().info("[fishing] enabled=" + plugin.getConfig().getBoolean("fishing.enabled", true)
                + ", weapon-chance=" + plugin.getConfig().getDouble("fishing.weapon-chance-percent", 0.1)
                + "%, loot-table=" + plugin.getConfig().getBoolean("fishing.loot-table", true)
                + " (" + loot.size() + " entries), weapons registered=" + registry.ids().size());
    }

    // run late, before the item spawns
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        boolean debug = plugin.getConfig().getBoolean("fishing.debug", false);
        if (debug) plugin.getLogger().info("[fishing] event state=" + event.getState()
                + " caught=" + (event.getCaught() == null ? "null" : event.getCaught().getType()));
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        if (!plugin.getConfig().getBoolean("fishing.enabled", true)) return;
        if (!(event.getCaught() instanceof Item caught)) return;

        Player player = event.getPlayer();

        boolean direct = plugin.getConfig().getBoolean("fishing.direct-to-inventory", true);

        // weapon roll first
        if (roll("fishing.weapon-chance-percent", 0.1)) {
            ItemStack weapon = randomWeapon();
            if (weapon != null) {
                give(player, caught, weapon, direct);
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
                announce(player, weapon);
                if (debug) plugin.getLogger().info("[fishing] " + player.getName() + " caught weapon " + weapon.getType());
                return;
            }
            plugin.getLogger().warning("[fishing] Weapon roll succeeded but no weapon could be created (registry empty?)");
        }

        LootEntry entry = plugin.getConfig().getBoolean("fishing.loot-table", true) ? loot.pick() : null;
        ItemStack drop = entry == null ? null : loot.make(entry, loot.randomAmount(entry));
        if (drop == null || drop.isEmpty()) {
            // no table result: keep vanilla catch
            if (direct) give(player, caught, caught.getItemStack().clone(), true);
            return;
        }
        give(player, caught, drop, direct);
        if (loot.worthAnnouncing(entry)) announce(player, drop);
        if (debug) plugin.getLogger().info("[fishing] " + player.getName() + " caught " + drop.getAmount() + "x " + drop.getType()
                + " (" + entry.kind().id() + ")");
    }

    /** Adds to inventory, or swaps the hooked item. */
    private void give(Player player, Item caught, ItemStack stack, boolean direct) {
        if (!direct) {
            replaceCatch(caught, stack);
            return;
        }
        // vanilla item spawns after the event, so remove next tick;
        // it can't be picked up meanwhile
        caught.setPickupDelay(Short.MAX_VALUE);
        caught.setVelocity(new org.bukkit.util.Vector(0, 0, 0));
        plugin.getServer().getScheduler().runTask(plugin, caught::remove);

        Map<Integer, ItemStack> leftover = player.getInventory().addItem(stack.clone());
        for (ItemStack rest : leftover.values()) {
            Item dropped = player.getWorld().dropItem(player.getLocation(), rest);
            dropped.setPickupDelay(0);
            dropped.setOwner(player.getUniqueId());
        }
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.4f, 1.2f);
    }

    private ItemStack randomWeapon() {
        List<String> ids = new ArrayList<>(registry.ids().stream().filter(allowed).toList()); // filter drops limited weapons
        if (ids.isEmpty()) return null;
        // retry in case one fails to build
        for (int attempt = 0; attempt < 3; attempt++) {
            ItemStack weapon = registry.create(ids.get(ThreadLocalRandom.current().nextInt(ids.size())));
            if (weapon != null && !weapon.isEmpty()) return weapon;
        }
        return null;
    }

    /** Swaps the loot entity's item, and re-checks next tick in case it was reverted. */
    private void replaceCatch(Item caught, ItemStack replacement) {
        caught.setItemStack(replacement.clone());
        caught.setPickupDelay(0);
        caught.setInvulnerable(true);

        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!caught.isValid()) return; // already picked up
            if (caught.getItemStack().isSimilar(replacement)) return;
            plugin.getLogger().warning("[fishing] Catch was overwritten by " + caught.getItemStack().getType()
                    + " after we set it; re-dropping the custom item.");
            Item fresh = caught.getWorld().dropItem(caught.getLocation(), replacement.clone());
            fresh.setVelocity(caught.getVelocity());
            fresh.setPickupDelay(0);
            fresh.setInvulnerable(true);
            caught.remove();
        });
    }

    private void announce(Player player, ItemStack stack) {
        player.sendMessage(Component.text("You fished up ", NamedTextColor.GOLD)
                .append(stack.displayName()).append(Component.text("!", NamedTextColor.GOLD)));
    }

    private boolean roll(String path, double defaultPercent) {
        double percent = plugin.getConfig().getDouble(path, defaultPercent);
        return percent > 0 && ThreadLocalRandom.current().nextDouble() * 100.0 < percent;
    }
}