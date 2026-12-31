package net.rose.customplugin.feature.bank;

import net.rose.customplugin.weapon.killtoken.KillToken;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Each player's banked kill tokens. The balance is kept on the player itself, so it is saved in the same file as their
 * inventory: a crash can't leave the tokens in both places, or in neither.
 */
public final class Bank {

    /** The most tokens that fit in the storage slots (36 stacks of 64). */
    private static final int MOST_CARRIED = 36 * 64;

    private final NamespacedKey key;
    private final KillToken killToken;

    public Bank(JavaPlugin plugin, KillToken killToken) {
        this.key = new NamespacedKey(plugin, "bank_balance");
        this.killToken = killToken;
    }

    public long balance(Player player) {
        return player.getPersistentDataContainer().getOrDefault(key, PersistentDataType.LONG, 0L);
    }

    /** Kill tokens the player is carrying. */
    public int carried(Player player) {
        return killToken.count(player.getInventory());
    }

    /** Moves up to {@code amount} carried tokens into the bank, and returns how many were moved. */
    public int deposit(Player player, int amount) {
        long balance = balance(player);
        int moving = (int) Math.min(Math.min(amount, carried(player)), Long.MAX_VALUE - balance);
        if (moving <= 0 || !killToken.take(player.getInventory(), moving)) return 0;
        set(player, balance + moving);
        return moving;
    }

    /** Moves up to {@code amount} banked tokens into the inventory, as many as fit, and returns how many were moved. */
    public int withdraw(Player player, int amount) {
        long balance = balance(player);
        int wanted = (int) Math.min(Math.min(amount, MOST_CARRIED), balance);
        if (wanted <= 0) return 0;

        int left = 0;
        for (ItemStack stack : player.getInventory().addItem(killToken.create(wanted)).values()) {
            left += stack.getAmount();
        }
        int moved = wanted - left;
        if (moved > 0) set(player, balance - moved);
        return moved;
    }

    private void set(Player player, long balance) {
        player.getPersistentDataContainer().set(key, PersistentDataType.LONG, balance);
    }
}
