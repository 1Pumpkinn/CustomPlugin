package net.rose.customPlugin.util;

import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;

/** Small helpers about the armor a player is wearing. */
public final class Armor {

    private Armor() {
    }

    /** How many of the four armor slots hold a real armor piece (a pumpkin or a skull on the head is not armor). */
    public static int pieces(LivingEntity entity) {
        EntityEquipment equipment = entity.getEquipment();
        if (equipment == null) return 0;
        int pieces = 0;
        for (ItemStack piece : equipment.getArmorContents()) {
            if (piece == null || piece.isEmpty()) continue;
            String name = piece.getType().name();
            if (name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE") || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS")) {
                pieces++;
            }
        }
        return pieces;
    }

    /** True if the player (or mannequin, mob...) wears no armor at all. */
    public static boolean isNaked(LivingEntity entity) {
        return pieces(entity) == 0;
    }
}
