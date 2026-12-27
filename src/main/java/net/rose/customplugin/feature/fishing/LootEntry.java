package net.rose.customplugin.feature.fishing;

import org.bukkit.inventory.ItemStack;

/**
 * One thing a catch can turn into: what it is, how likely it is compared to the other entries (its weight) and how
 * many of it you get (a random number from {@code min} to {@code max}, both included).
 *
 * <ul>
 *   <li>{@link Kind#ITEM}: {@code item} is given as it is (name, enchants and custom data included).</li>
 *   <li>{@link Kind#KILL_TOKEN}: that many Kill Tokens.</li>
 *   <li>{@link Kind#CRATE_KEY}: that many keys of the crate {@code crateId}. The key is made when it is caught, so it
 *       always has the crate's current key name and key model.</li>
 * </ul>
 */
public record LootEntry(Kind kind, ItemStack item, String crateId, int min, int max, double weight) {

    public enum Kind {
        ITEM("item"),
        KILL_TOKEN("kill-token"),
        CRATE_KEY("crate-key");

        private final String id;

        Kind(String id) {
            this.id = id;
        }

        /** The name used in fishing-loot.yml. */
        public String id() {
            return id;
        }

        public static Kind parse(String text) {
            if (text == null) return null;
            for (Kind kind : values()) {
                if (kind.id.equalsIgnoreCase(text.trim())) return kind;
            }
            return null;
        }
    }

    public static final int MAX_AMOUNT = 64;

    public LootEntry {
        item = item == null ? null : item.clone();
        min = Math.max(1, Math.min(MAX_AMOUNT, min));
        max = Math.max(min, Math.min(MAX_AMOUNT, max));
        weight = Math.max(0.0001, weight);
    }

    public static LootEntry item(ItemStack item, int min, int max, double weight) {
        return new LootEntry(Kind.ITEM, item, null, min, max, weight);
    }

    public static LootEntry killToken(int min, int max, double weight) {
        return new LootEntry(Kind.KILL_TOKEN, null, null, min, max, weight);
    }

    public static LootEntry crateKey(String crateId, int min, int max, double weight) {
        return new LootEntry(Kind.CRATE_KEY, null, crateId, min, max, weight);
    }

    @Override
    public ItemStack item() {
        return item == null ? null : item.clone();
    }

    public LootEntry withWeight(double newWeight) {
        return new LootEntry(kind, item, crateId, min, max, newWeight);
    }

    public LootEntry withAmount(int newMin, int newMax) {
        return new LootEntry(kind, item, crateId, newMin, newMax, weight);
    }

    /** "3" or "1-8". */
    public String amountText() {
        return min == max ? String.valueOf(min) : min + "-" + max;
    }
}
