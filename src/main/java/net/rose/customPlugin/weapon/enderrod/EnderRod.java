package net.rose.customPlugin.weapon.enderrod;

import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** A fishing rod primed with the offhand key (F): the next bobber that hits or is reeled in on a player or mob swaps places with them. */
public final class EnderRod extends CustomWeapon {

    public static final TextColor TEAL = TextColor.color(0x2FD6A8);

    public EnderRod(JavaPlugin plugin) {
        super(plugin, "enderrod", "ender_rod", "Ender Rod", TEAL, Material.FISHING_ROD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Prime the rod: your next bobber swaps you with the player or mob it hits or is hooked on when you reel it in"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        return new EnderRodListener(context, this, new EnderHooks());
    }

    @Override
    public int defaultTier() {
        return 3;
    }

    @Override
    public int defaultPrice() {
        return 24;
    }
}
