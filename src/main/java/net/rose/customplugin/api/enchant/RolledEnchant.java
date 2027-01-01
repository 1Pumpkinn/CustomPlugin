package net.rose.customplugin.api.enchant;

/** One enchant at one level, as rolled by the forge. */
public record RolledEnchant(CustomEnchant enchant, int level) {

    public RolledEnchant {
        if (level < 1 || level > enchant.maxLevel()) {
            throw new IllegalArgumentException("Level " + level + " is out of range for " + enchant.id());
        }
    }
}
