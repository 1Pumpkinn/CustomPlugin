package net.rose.customplugin.api.enchant;

import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Base class for forge enchants. Register each one with {@link EnchantRegistry#register}.
 *
 * <pre>
 * public final class MyEnchant extends CustomEnchant {
 *     public MyEnchant() {
 *         super("my_enchant", "My Enchant", EnchantRarity.RARE, 3, EnchantTarget.MACE);
 *     }
 * }
 * </pre>
 */
public abstract class CustomEnchant {

    private final String id;
    private final String displayName;
    private final EnchantRarity rarity;
    private final int maxLevel;
    private final Set<EnchantTarget> targets;

    /**
     * @param id          saved on items, so never change it; lowercase letters, digits and underscores
     * @param displayName shown name
     * @param rarity      rarity pool it is rolled from
     * @param maxLevel    levels 1 to this, each equally likely
     * @param first       weapon type it works on
     * @param rest        further weapon types
     */
    protected CustomEnchant(String id, String displayName, EnchantRarity rarity, int maxLevel,
                            EnchantTarget first, EnchantTarget... rest) {
        if (!id.matches("[a-z0-9_]+")) throw new IllegalArgumentException("Bad enchant id: " + id);
        if (maxLevel < 1) throw new IllegalArgumentException("Max level of " + id + " must be at least 1");
        this.id = id;
        this.displayName = displayName;
        this.rarity = rarity;
        this.maxLevel = maxLevel;
        EnchantTarget[] all = new EnchantTarget[rest.length + 1];
        all[0] = first;
        System.arraycopy(rest, 0, all, 1, rest.length);
        this.targets = Set.of(all);
    }

    /** Whether it can be rolled for this item. Override to narrow it, e.g. to one custom weapon. */
    public boolean canEnchant(ItemStack item) {
        return targets.stream().anyMatch(target -> target.matches(item.getType()));
    }

    /** Called when the forge puts this enchant on an item. Override to change the item itself. */
    public void onApply(ItemStack item, int level) {
    }

    /** Called when the enchant is taken off an item, to undo {@link #onApply}. */
    public void onRemove(ItemStack item) {
    }

    /** Listener with the enchant's effect, or null. Called once, at registration. */
    @Nullable
    public Listener createListener(JavaPlugin plugin) {
        return null;
    }

    public final String id() {
        return id;
    }

    public final String displayName() {
        return displayName;
    }

    public final EnchantRarity rarity() {
        return rarity;
    }

    public final int maxLevel() {
        return maxLevel;
    }

    public final Set<EnchantTarget> targets() {
        return targets;
    }
}
