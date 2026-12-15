package net.rose.customPlugin.util;

import org.bukkit.inventory.EquipmentSlot;

/** The durability every custom armor piece has (Turtle armor, Santa Hat, Santa Leggings, Santa Boots), by the slot it is worn in. */
public final class ArmorDurability {

    public static final int HELMET = 610;
    public static final int CHESTPLATE = 888;
    public static final int LEGGINGS = 832;
    public static final int BOOTS = 721;

    private ArmorDurability() {
    }

    /** The durability of an armor piece worn in this slot. */
    public static int forSlot(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> HELMET;
            case CHEST -> CHESTPLATE;
            case LEGS -> LEGGINGS;
            case FEET -> BOOTS;
            default -> throw new IllegalArgumentException("Not an armor slot: " + slot);
        };
    }
}
