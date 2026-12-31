package net.rose.customplugin.weapon.huntersbow;

import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** Reference weapon: item defined here, abilities in the listener. */
public final class HuntersBow extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xE8890C);

    public HuntersBow(JavaPlugin plugin) {
        super(plugin, "huntersbow", "hunters_bow", "Hunter's Bow", COLOR, Material.BOW);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Give every player within 15 blocks of you glowing for 5 seconds and do 1 heart to every player who is glowing"),
                Ability.passive("Your bow shots give glowing"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        return new HuntersBowListener(context, this);
    }
}
