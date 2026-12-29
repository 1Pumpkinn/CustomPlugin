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
 * Remembers, for every player, the weapon whose ability they primed or used last (the Mimic Wand copies it). A weapon
 * counts as used only when one of its abilities starts a cooldown or is primed (every weapon's listener reports that
 * through its own {@link net.rose.customplugin.api.cooldown.CooldownBars} view); plain hits and shots do not count.
 * Also learns which cooldown ids each weapon uses, so a copy of it can be kept apart from the real one. Kept in
 * memory only; a player is forgotten when they leave.
 */
public final class LastUsedWeapons implements Listener {

    private final Map<UUID, CustomWeapon> last = new HashMap<>();
    private final Map<CustomWeapon, Set<String>> cooldownIds = new HashMap<>();

    private BiConsumer<Player, CustomWeapon> onUse = (player, weapon) -> { };

    /** Told about every ability use, of any weapon. */
    public void onUse(BiConsumer<Player, CustomWeapon> listener) {
        this.onUse = listener;
    }

    /** The player primed or used an ability of this weapon just now. Weapons the Mimic Wand cannot copy are not remembered. */
    public void record(Player player, CustomWeapon weapon, String cooldownId) {
        onUse.accept(player, weapon);
        if (!weapon.mimickable()) return;
        last.put(player.getUniqueId(), weapon);
        cooldownIds.computeIfAbsent(weapon, w -> new HashSet<>()).add(cooldownId);
    }

    /** The weapon whose ability the player primed or used last, or null if they have not since they joined. */
    public CustomWeapon lastUsedBy(Player player) {
        return last.get(player.getUniqueId());
    }

    /** Every cooldown id this weapon has been seen to start or prime (a copy of the set). */
    public Set<String> cooldownIdsOf(CustomWeapon weapon) {
        Set<String> ids = cooldownIds.get(weapon);
        return ids == null ? new HashSet<>() : new HashSet<>(ids);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        last.remove(event.getPlayer().getUniqueId());
    }
}
