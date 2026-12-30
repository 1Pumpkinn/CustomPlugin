package net.rose.customplugin.weapon.unoreverseshield;

import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Vanilla armor, Resistance and Protection maths, used for Uno Reverse reflected damage. */
final class ArmorMitigation {

    /** Vanilla cap (80%). */
    private static final double MAX_ENCHANT_POINTS = 20.0;
    private static final double MAX_ARMOR_REDUCTION_POINTS = 20.0;

    private ArmorMitigation() {
    }

    /**
     * @param victim whose defences apply
     * @param damage raw damage
     * @param cause  decides which protections count
     * @return reduced damage, never negative
     */
    static double reduce(LivingEntity victim, double damage, DamageCause cause) {
        if (damage <= 0) return 0;
        double result = damage;

        result = afterArmor(victim, result);
        result = afterResistance(victim, result);
        result = afterEnchantments(victim, result, cause);

        return Math.max(0, result);
    }

    /** Armor and toughness. */
    private static double afterArmor(LivingEntity victim, double damage) {
        double armor = attribute(victim, Attribute.ARMOR);
        if (armor <= 0) return damage;
        double toughness = attribute(victim, Attribute.ARMOR_TOUGHNESS);

        double points = Math.min(MAX_ARMOR_REDUCTION_POINTS,
                Math.max(armor / 5.0, armor - damage / (2.0 + toughness / 4.0)));
        return damage * (1.0 - points / 25.0);
    }

    /** 20% per level. */
    private static double afterResistance(LivingEntity victim, double damage) {
        PotionEffect resistance = victim.getPotionEffect(PotionEffectType.RESISTANCE);
        if (resistance == null) return damage;
        double reduction = Math.min(1.0, (resistance.getAmplifier() + 1) * 0.2);
        return damage * (1.0 - reduction);
    }

    /** Protection plus the matching specific type. */
    private static double afterEnchantments(LivingEntity victim, double damage, DamageCause cause) {
        EntityEquipment equipment = victim.getEquipment();
        if (equipment == null) return damage;

        double points = 0;
        for (ItemStack piece : equipment.getArmorContents()) {
            if (piece == null || piece.getType().isAir()) continue;
            points += piece.getEnchantmentLevel(Enchantment.PROTECTION);
            switch (cause) {
                case PROJECTILE -> points += 2.0 * piece.getEnchantmentLevel(Enchantment.PROJECTILE_PROTECTION);
                case BLOCK_EXPLOSION, ENTITY_EXPLOSION ->
                        points += 2.0 * piece.getEnchantmentLevel(Enchantment.BLAST_PROTECTION);
                case FIRE, FIRE_TICK, LAVA, HOT_FLOOR ->
                        points += 2.0 * piece.getEnchantmentLevel(Enchantment.FIRE_PROTECTION);
                default -> {
                }
            }
        }
        points = Math.min(MAX_ENCHANT_POINTS, points);
        return damage * (1.0 - points / 25.0);
    }

    private static double attribute(LivingEntity entity, Attribute attribute) {
        AttributeInstance instance = entity.getAttribute(attribute);
        return instance == null ? 0 : instance.getValue();
    }
}
