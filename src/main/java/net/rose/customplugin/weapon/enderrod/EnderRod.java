package net.rose.customplugin.weapon.enderrod;

import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Set;

/** Fishing rod: F primes it, and the next bobber to hit or reel in a target swaps places with them. */
public final class EnderRod extends CustomWeapon {

    public static final TextColor TEAL = TextColor.color(0x2FD6A8);

    public EnderRod(JavaPlugin plugin) {
        super(plugin, "enderrod", "ender_rod", "Ender Rod", TEAL, Material.FISHING_ROD);
    }

    /** A fighting rod, not a fishing one. Also taken off existing copies. */
    @Override
    protected Set<String> skippedEnchants() {
        return Set.of("lure", "luck_of_the_sea");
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
}
