package net.rose.customPlugin.api;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Knows every weapon listener, so the offhand key (F) can go to the right weapon: the one in the main hand first,
 * and the one in the offhand when the main-hand weapon could not use its ability (cooldown, nothing to hit...).
 */
public final class OffhandRouter {

    private final List<AbilityListener<?>> listeners = new ArrayList<>();
    private Predicate<Player> offhandBlocked = player -> false;

    void register(AbilityListener<?> listener) {
        listeners.add(listener);
    }

    /** Lets the weapon limit stop a disabled offhand weapon from taking over the key. */
    public void blockOffhandWhen(Predicate<Player> blocked) {
        this.offhandBlocked = blocked;
    }

    public boolean isOffhandBlocked(Player player) {
        return offhandBlocked.test(player);
    }

    /** The listener of the weapon this stack is, other than {@code except}; null if it is not a custom weapon. */
    AbilityListener<?> listenerHolding(ItemStack item, AbilityListener<?> except) {
        if (item == null || item.isEmpty()) return null;
        for (AbilityListener<?> listener : listeners) {
            if (listener != except && listener.weapon.isWeapon(item)) return listener;
        }
        return null;
    }

    /** Whether the stack is any registered custom weapon. */
    public boolean isCustomWeapon(ItemStack item) {
        return listenerHolding(item, null) != null;
    }
}
