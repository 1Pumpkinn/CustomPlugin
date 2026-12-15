package net.rose.customPlugin.weapon.snowbow;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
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

    private IceBlockEffect ice;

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
        ice = new IceBlockEffect(context.plugin());
        return new SnowBowListener(context, this, ice);
    }

    /** Thaws everything still trapped and removes every ice block display. */
    @Override
    public void onDisable() {
        if (ice != null) ice.shutdown();
    }

    /** A Christmas weapon: never sold. */
    @Override
    public boolean soldInShop() {
        return false;
    }

    /** Only named rewards (the advent calendar, /weapon) give it out: no random reward (events, contracts, fishing) can pick it. */
    @Override
    public boolean limited() {
        return true;
    }

    /** Not even a contract or event that names it can hand it out: the advent calendar is the only source. */
    @Override
    public boolean namedRewardAllowed() {
        return false;
    }

    @Override
    public int defaultTier() {
        return 2;
    }

    @Override
    public int defaultPrice() {
        return 20;
    }
}
