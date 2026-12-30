package net.rose.customplugin.weapon.krampusfork;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** Trident with abilities in {@link KrampusForkListener}, {@link HotbarLocks} and {@link KrampusForkVisual}. */
public final class KrampusFork extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xB3261E);

    /** Hotbar lock duration. */
    public static final int LOCK_SECONDS = 8;
    /** Extra durability damage to each armor piece. */
    public static final int EXTRA_ARMOR_WEAR = 3;

    public KrampusFork(JavaPlugin plugin) {
        super(plugin, "krampusfork", "krampus_fork", "Krampus Fork", COLOR, Material.TRIDENT);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Prime your next hit it locks one random item in the players's hotbar for "
                        + LOCK_SECONDS + "s, so they can't use it"),
                Ability.passive("Fully charged hits drain " + EXTRA_ARMOR_WEAR + " extra durability from every piece of the target's armor"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        HotbarLocks locks = new HotbarLocks(context.plugin());
        KrampusForkVisual visual = new KrampusForkVisual(context.plugin());
        context.onDisable(locks::shutdown);
        context.onDisable(visual::removeAll);
        return new KrampusForkListener(context, this, locks, visual);
    }
}
