package net.rose.customplugin.api;

import net.rose.customplugin.api.weapon.CustomWeapon;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * Knows every weapon listener, so the offhand key (F) can go to the right weapon: the one in the main hand first,
 * and the one in the offhand when the main-hand weapon could not use its ability (cooldown, nothing to hit...).
 */
public final class OffhandRouter {

    private final List<AbilityListener<?>> listeners = new ArrayList<>();
    private Predicate<Player> offhandBlocked = player -> false;
    private BiPredicate<Player, EquipmentSlot> handDisabled = (player, hand) -> false;

    void register(AbilityListener<?> listener) {
        listeners.add(listener);
    }

    /** Lets the weapon limit stop a disabled offhand weapon from taking over the key. */
    public void blockOffhandWhen(Predicate<Player> blocked) {
        this.offhandBlocked = blocked;
    }

    /** Lets the weapon limit tell passives whether the weapon in a hand is disabled. */
    public void disableHandWhen(BiPredicate<Player, EquipmentSlot> disabled) {
        this.handDisabled = disabled;
    }

    /** True if the player holds {@code weapon} in the main hand and the weapon limit has not disabled it. */
    public boolean wields(Player player, CustomWeapon weapon) {
        return weapon.isWeapon(player.getInventory().getItemInMainHand())
                && !isDisabledIn(player, EquipmentSlot.HAND);
    }

    /** Whether the weapon limit has disabled whatever is in this hand (false if it is not a weapon). */
    public boolean isDisabledIn(Player player, EquipmentSlot hand) {
        return handDisabled.test(player, hand);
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

    /**
     * The weapon this stack is was taken away from the player without being dropped (the Mimic Wand turned back):
     * whatever it had armed or running is cancelled, as if they had dropped it. Does nothing for other items.
     */
    public void weaponReleased(Player player, ItemStack item) {
        AbilityListener<?> listener = listenerHolding(item, null);
        if (listener != null) listener.release(player);
    }

    /** Whether the stack is any registered custom weapon. */
    public boolean isCustomWeapon(ItemStack item) {
        return listenerHolding(item, null) != null;
    }
}
