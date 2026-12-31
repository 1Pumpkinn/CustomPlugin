package net.rose.customplugin.weapon.bloodthirstscythe;

import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class BloodthirstScythe extends CustomWeapon {

    public static final TextColor BLOOD = TextColor.color(0xC4121F);

    public BloodthirstScythe(JavaPlugin plugin) {
        super(plugin, "bloodthirstscythe", "bloodthirst_scythe", "Bloodthirst Scythe", BLOOD, Material.NETHERITE_SWORD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Enter a frenzy for 10 seconds where you do 1:1 lifesteal damage, but if you are hit during this time the ability is canceled"),
                Ability.passive("Every hit you do stores the attack damage to be used later"),
                Ability.of("Crouch + Offhand", "Use all of your stored health to heal yourself up to 4 hearts"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was drained dry by <killer>'s <weapon>",
                "<killer> swept <victim> away with the <weapon>",
                "<victim> fed <killer>'s <weapon>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        return new BloodthirstScytheListener(context, this);
    }
}
