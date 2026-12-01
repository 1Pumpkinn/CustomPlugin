package net.rose.customPlugin.weapon.tricksterbow;

import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class TricksterBow extends CustomWeapon {

    public TricksterBow(JavaPlugin plugin) {
        super(plugin, "tricksterbow", "trickster_bow", "Trickster Bow", NamedTextColor.LIGHT_PURPLE, Material.BOW);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Prime your next arrow to inflict a random negative potion effect on whatever it hits"),
                Ability.passive("Arrows have a 5% chance to swap two random item slots in the inventory of the player it hit"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        return new TricksterBowListener(context, this);
    }

    @Override
    public int defaultTier() {
        return 2;
    }

    @Override
    public int defaultPrice() {
        return 32;
    }
}
