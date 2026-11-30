package net.rose.customPlugin.weapon.enderrod;

import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * A fishing rod that casts an ender-pearl-looking bobber. Where it lands you teleport; if it hits a player or mob
 * you swap places with them instead. One item does both, so there is nothing to switch between.
 */
public final class EnderRod extends CustomWeapon {

    public static final TextColor TEAL = TextColor.color(0x2FD6A8);

    public EnderRod(JavaPlugin plugin) {
        super(plugin, "enderrod", "ender_rod", "Ender Rod", TEAL, Material.FISHING_ROD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.of("Right-click", "Cast the bobber: teleport to where it lands"),
                Ability.of("Right-click", "Hit a player or mob with the bobber to swap places with them"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        return new EnderRodListener(context, this, new EnderBobbers(context.plugin()));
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
