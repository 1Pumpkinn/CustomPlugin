package net.rose.customplugin.api.weapon;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Last weapon each player used an ability of (for the Mimic Wand), and each weapon's cooldown ids. Plain hits
 * don't count. Memory only.
 */
public final class LastUsedWeapons implements Listener {

    private final Map<UUID, CustomWeapon> last = new HashMap<>();
    private final Map<CustomWeapon, Set<String>> cooldownIds = new HashMap<>();

    private BiConsumer<Player, CustomWeapon> onUse = (player, weapon) -> { };

    /** Listens for every ability use. */
    public void onUse(BiConsumer<Player, CustomWeapon> listener) {
        this.onUse = listener;
    }

    /** Records a use; non-mimickable weapons are ignored. */
    public void record(Player player, CustomWeapon weapon, String cooldownId) {
        onUse.accept(player, weapon);
        if (!weapon.mimickable()) return;
        last.put(player.getUniqueId(), weapon);
        cooldownIds.computeIfAbsent(weapon, w -> new HashSet<>()).add(cooldownId);
    }

    /** Last used weapon, or null. */
    public CustomWeapon lastUsedBy(Player player) {
        return last.get(player.getUniqueId());
    }

    /** Copy of the weapon's known cooldown ids. */
    public Set<String> cooldownIdsOf(CustomWeapon weapon) {
        Set<String> ids = cooldownIds.get(weapon);
        return ids == null ? new HashSet<>() : new HashSet<>(ids);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        last.remove(event.getPlayer().getUniqueId());
    }
}
