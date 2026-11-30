package net.rose.customPlugin.api;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Remembers, for every player, the last custom weapon they used (the Mimic Wand copies it). A weapon counts as used
 * when one of its abilities starts a cooldown or is primed (every weapon's listener reports that through its own
 * {@link net.rose.customPlugin.api.cooldown.CooldownBars} view), and when the player hits something with it in hand
 * or shoots it. Kept in memory only and forgotten when the player leaves.
 */
public final class LastUsedWeapons implements Listener {

    private final Map<UUID, CustomWeapon> last = new HashMap<>();
    private final List<CustomWeapon> weapons = new ArrayList<>();

    /** Called by {@link WeaponManager#register} for every weapon. */
    void track(CustomWeapon weapon) {
        weapons.add(weapon);
    }

    /** The player used this weapon just now. Weapons the Mimic Wand cannot copy are not remembered. */
    public void record(Player player, CustomWeapon weapon) {
        if (weapon.mimickable()) last.put(player.getUniqueId(), weapon);
    }

    /** The last custom weapon the player used, or null if they have not used one since they joined. */
    public CustomWeapon lastUsedBy(Player player) {
        return last.get(player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player) recordHeld(player, player.getInventory().getItemInMainHand());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (event.getEntity() instanceof Player player) recordHeld(player, event.getBow());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        last.remove(event.getPlayer().getUniqueId());
    }

    private void recordHeld(Player player, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        for (CustomWeapon weapon : weapons) {
            if (weapon.isWeapon(stack)) {
                record(player, weapon);
                return;
            }
        }
    }
}
