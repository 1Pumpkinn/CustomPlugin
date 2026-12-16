package net.rose.customPlugin.listener;

import net.rose.customPlugin.api.registry.WeaponRegistry;
import net.rose.customPlugin.fishing.FishingLoot;
import net.rose.customPlugin.fishing.LootEntry;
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
import java.util.concurrent.ThreadLocalRandom;

/**
 * Fishing overhaul. A catch first has a small chance (fishing.weapon-chance-percent in weapons.yml, 0.1 by default)
 * to be a random custom weapon. Otherwise it is replaced by a roll on the fishing loot table (fishing-loot.yml,
 * editable in game with /fishLootable): fish, pufferfish, nautilus shells, 1-8 kill tokens, bronze / silver / gold
 * crate keys... The vanilla loot (including the junk and treasure) is not used while the table is on.
 */
public final class FishingWeaponListener implements Listener {

    /**
     * Christmas items that must never be fished up, whatever else says about them. (The Peppermint Candy is not a
     * registry weapon, so the weapon roll can never produce it; the two weapons below are also {@code limited()}.)
     */
    private static final java.util.Set<String> NEVER_FISHED = java.util.Set.of("peppermintcutlass", "santahat", "santaleggings", "santaboots", "gingerbreadshield", "krampusfork", "snowbow");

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

    // MONITOR-adjacent on purpose: run late so nothing else rewrites the catch after us, but still before the item
    // is added to the world (the event fires while the loot entity exists but is not spawned yet).
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        boolean debug = plugin.getConfig().getBoolean("fishing.debug", false);
        if (debug) plugin.getLogger().info("[fishing] event state=" + event.getState()
                + " caught=" + (event.getCaught() == null ? "null" : event.getCaught().getType()));
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        if (!plugin.getConfig().getBoolean("fishing.enabled", true)) return;
        if (!(event.getCaught() instanceof Item caught)) return;

        Player player = event.getPlayer();

        // Weapons first: a rare roll that replaces the catch. Everything else comes from the loot table below.
        if (roll("fishing.weapon-chance-percent", 0.1)) {
            ItemStack weapon = randomWeapon();
            if (weapon != null) {
                replaceCatch(caught, weapon);
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
                announce(player, weapon);
                if (debug) plugin.getLogger().info("[fishing] " + player.getName() + " caught weapon " + weapon.getType());
                return;
            }
            plugin.getLogger().warning("[fishing] Weapon roll succeeded but no weapon could be created (registry empty?)");
        }

        if (!plugin.getConfig().getBoolean("fishing.loot-table", true)) return;

        LootEntry entry = loot.pick();
        if (entry == null) return; // nothing in the table can be caught: leave the vanilla catch alone
        ItemStack drop = loot.make(entry, loot.randomAmount(entry));
        if (drop == null || drop.isEmpty()) return;
        replaceCatch(caught, drop);
        if (loot.worthAnnouncing(entry)) announce(player, drop);
        if (debug) plugin.getLogger().info("[fishing] " + player.getName() + " caught " + drop.getAmount() + "x " + drop.getType()
                + " (" + entry.kind().id() + ")");
    }

    private ItemStack randomWeapon() {
        List<String> ids = new ArrayList<>(registry.ids().stream().filter(id -> !NEVER_FISHED.contains(id)).filter(allowed).toList()); // limited and Christmas items are left out
        if (ids.isEmpty()) return null;
        // Try a few picks in case one weapon fails to build, instead of silently giving up.
        for (int attempt = 0; attempt < 3; attempt++) {
            ItemStack weapon = registry.create(ids.get(ThreadLocalRandom.current().nextInt(ids.size())));
            if (weapon != null && !weapon.isEmpty()) return weapon;
        }
        return null;
    }

    /**
     * Swaps the loot in place; the same entity keeps flying to the player, so it behaves like any other catch.
     * One tick later it checks the swap really stuck. If something put the vanilla loot back (or the entity was
     * replaced), the vanilla item is removed and the replacement is dropped at the same spot with the same motion.
     */
    private void replaceCatch(Item caught, ItemStack replacement) {
        caught.setItemStack(replacement.clone());
        caught.setPickupDelay(0);
        caught.setInvulnerable(true);

        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!caught.isValid()) return; // already picked up, which means the player got what we set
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
