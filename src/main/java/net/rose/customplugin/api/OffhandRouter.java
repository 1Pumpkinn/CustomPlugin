package net.rose.customplugin.api;

import net.rose.customplugin.api.weapon.CustomWeapon;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/** Routes F to the main-hand weapon, then the offhand one if unused. */
public final class OffhandRouter {

    private final List<AbilityListener<?>> listeners = new ArrayList<>();
    private Predicate<Player> offhandBlocked = player -> false;
    private BiPredicate<Player, EquipmentSlot> handDisabled = (player, hand) -> false;

    void register(AbilityListener<?> listener) {
        listeners.add(listener);
    }

    /** Lets the weapon limit block the offhand. */
    public void blockOffhandWhen(Predicate<Player> blocked) {
        this.offhandBlocked = blocked;
    }

    /** Lets the weapon limit disable a hand. */
    public void disableHandWhen(BiPredicate<Player, EquipmentSlot> disabled) {
        this.handDisabled = disabled;
    }

    /** Held in main hand and not disabled. */
    public boolean wields(Player player, CustomWeapon weapon) {
        return weapon.isWeapon(player.getInventory().getItemInMainHand())
                && !isDisabledIn(player, EquipmentSlot.HAND);
    }

    /** Whether the weapon in this hand is disabled. */
    public boolean isDisabledIn(Player player, EquipmentSlot hand) {
        return handDisabled.test(player, hand);
    }

    public boolean isOffhandBlocked(Player player) {
        return offhandBlocked.test(player);
    }

    /** Listener for this stack's weapon, excluding {@code except}; or null. */
    AbilityListener<?> listenerHolding(ItemStack item, AbilityListener<?> except) {
        if (item == null || item.isEmpty()) return null;
        for (AbilityListener<?> listener : listeners) {
            if (listener != except && listener.weapon.isWeapon(item)) return listener;
        }
        return null;
    }

    /** Cancels anything a removed weapon had running, as if dropped. */
    public void weaponReleased(Player player, ItemStack item) {
        AbilityListener<?> listener = listenerHolding(item, null);
        if (listener != null) listener.release(player);
    }

    /** Whether this is a custom weapon. */
    public boolean isCustomWeapon(ItemStack item) {
        return listenerHolding(item, null) != null;
    }
}
