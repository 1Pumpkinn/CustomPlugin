package net.rose.customplugin.weapon.tideblade;

import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class TideBlade extends CustomWeapon {

    public TideBlade(JavaPlugin plugin) {
        super(plugin, "tideblade", "tide_blade", "Tide Blade", NamedTextColor.AQUA, Material.NETHERITE_SWORD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("The next player you hit starts drowning for 8 seconds"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was dragged under by <killer>'s <weapon>",
                "<killer> drowned <victim> with the <weapon>",
                "<victim> forgot how to breathe thanks to <killer>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        return new TideBladeListener(context, this);
    }
}
