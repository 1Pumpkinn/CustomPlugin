package net.rose.customplugin.api.enchant;

import org.bukkit.Material;
import org.bukkit.Tag;

import java.util.function.Predicate;

/** Weapon types an enchant can go on, checked against the item's base material. */
public enum EnchantTarget {

    SWORD(Tag.ITEMS_SWORDS::isTagged),
    AXE(Tag.ITEMS_AXES::isTagged),
    SPEAR(Tag.ITEMS_SPEARS::isTagged),
    MACE(material -> material == Material.MACE),
    TRIDENT(material -> material == Material.TRIDENT),
    BOW(material -> material == Material.BOW),
    CROSSBOW(material -> material == Material.CROSSBOW);

    private final Predicate<Material> matcher;

    EnchantTarget(Predicate<Material> matcher) {
        this.matcher = matcher;
    }

    public boolean matches(Material material) {
        return matcher.test(material);
    }
}
