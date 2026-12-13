package net.rose.customPlugin.weapon.copperblade;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * A copper sword that oxidizes as it hits things, up to three stages. Its ability hits nearby players harder the more
 * oxidized it is, then scrapes it back to plain copper.
 */
public final class CopperBlade extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xE77C56);

    public CopperBlade(JavaPlugin plugin) {
        super(plugin, "copperblade", "copper_blade", "Copper Blade", COLOR, Material.COPPER_SWORD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Strike nearby players with lightning reset's oxidation when ability is used"),
                Ability.of("Exposed", "Slowness for 5s"),
                Ability.of("Weathered", "Slowness for 10s and Poison for 5s"),
                Ability.of("Oxidized", "Slowness and Poison for 10s, and you get Speed II for 10s"),
                Ability.passive("Every 15 hits oxidizes the blade one stage"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was struck down by <killer>'s <weapon>",
                "<victim> conducted too well near <killer>'s <weapon>");
    }

    @Override
    public int defaultTier() {
        return 2;
    }

    @Override
    public int defaultPrice() {
        return 32;
    }

    @Override
    public Listener createListener(WeaponContext context) {
        return new CopperBladeListener(context, this);
    }

    /** The oxidation is progress kept on the item, so the Mimic Wand does not copy it. */
    @Override
    public boolean mimickable() {
        return false;
    }
}
