package net.rose.customplugin.util;

import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;

/** Armor helpers. */
public final class Armor {

    private Armor() {
    }

    /** Worn armor pieces (skulls and pumpkins don't count). */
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

    /** Wearing no armor. */
    public static boolean isNaked(LivingEntity entity) {
        return pieces(entity) == 0;
    }
}
