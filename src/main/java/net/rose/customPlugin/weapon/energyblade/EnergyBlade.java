package net.rose.customPlugin.weapon.energyblade;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class EnergyBlade extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x5CC8FF);

    public EnergyBlade(JavaPlugin plugin) {
        super(plugin, "energyblade", "energy_blade", "Energy Blade", COLOR, Material.NETHERITE_SWORD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Shoot a small light beam out of the tip, dealing "
                        + EnergyBladeListener.BEAM_HEARTS + " hearts of true damage"),
                Ability.passive(EnergyBladeListener.ZAP_PERCENT + "% chance on hit to zap from the tip for "
                        + EnergyBladeListener.ZAP_HEARTS + " extra hearts of damage"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was zapped by <killer>'s <weapon>",
                "<killer> shocked <victim> with the <weapon>",
                "<victim> was caught in the light of <killer>'s <weapon>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        return new EnergyBladeListener(context, this);
    }

    @Override
    public int defaultTier() {
        return 3;
    }

    @Override
    public int defaultPrice() {
        return 8;
    }
}
