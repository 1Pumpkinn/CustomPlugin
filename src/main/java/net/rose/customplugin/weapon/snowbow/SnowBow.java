package net.rose.customplugin.weapon.snowbow;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * The Snow Bow: a bow with its own model ({@code customplugin:snow_bow}). Its abilities are in
 * {@link SnowBowListener}; the ice block a primed arrow traps its target in is kept by {@link IceBlockEffect}.
 *
 * <p>A Christmas weapon: only the advent calendar (and /weapon) gives it out.
 */
public final class SnowBow extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x8FD3FF);

    /** How long a primed arrow keeps its target trapped in the ice block. */
    public static final int ICE_SECONDS = 5;

    public SnowBow(JavaPlugin plugin) {
        super(plugin, "snowbow", "snow_bow", "Snow Bow", COLOR, Material.BOW);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Prime your next arrow to trap whatever it hits in an ice block for " + ICE_SECONDS
                        + "s: they can't move or be knocked back, but they can still look around"),
                Ability.passive("Arrows briefly give the target the powder snow effect"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        IceBlockEffect ice = new IceBlockEffect(context.plugin());
        context.onDisable(ice::shutdown);
        return new SnowBowListener(context, this, ice);
    }

    /** Thaws everything still trapped and removes every ice block display. */
}
