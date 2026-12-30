package net.rose.customplugin.util;

import org.bukkit.inventory.EquipmentSlot;

/** Custom armor durability by slot. */
public final class ArmorDurability {

    public static final int HELMET = 610;
    public static final int CHESTPLATE = 888;
    public static final int LEGGINGS = 832;
    public static final int BOOTS = 721;

    private ArmorDurability() {
    }

    /** Durability for a slot. */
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
