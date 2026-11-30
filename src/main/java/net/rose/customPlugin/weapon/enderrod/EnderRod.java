package net.rose.customPlugin.weapon.enderrod;

import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** A fishing rod whose offhand key (F) casts a hook; if it hits a player or mob you swap places with them. */
public final class EnderRod extends CustomWeapon {

    public static final TextColor TEAL = TextColor.color(0x2FD6A8);

    public EnderRod(JavaPlugin plugin) {
        super(plugin, "enderrod", "ender_rod", "Ender Rod", TEAL, Material.FISHING_ROD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Cast the hook: hit a player or mob to swap places with them"),
                Ability.use("Fish like a normal rod"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        return new EnderRodListener(context, this, new EnderHooks(context.plugin()));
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
