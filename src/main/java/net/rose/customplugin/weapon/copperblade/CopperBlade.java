package net.rose.customplugin.weapon.copperblade;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** Copper sword that oxidizes on hits (3 stages). Its ability scales with the stage, then resets it. */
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
    public Listener createListener(WeaponContext context) {
        return new CopperBladeListener(context, this);
    }

    /** Oxidation is item progress, so the Mimic Wand can't copy it. */
    @Override
    public boolean mimickable() {
        return false;
    }
}
