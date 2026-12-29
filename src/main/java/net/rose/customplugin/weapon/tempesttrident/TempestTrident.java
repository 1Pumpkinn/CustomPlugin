package net.rose.customplugin.weapon.tempesttrident;

import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class TempestTrident extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x3FC8E0);

    private final JavaPlugin plugin;

    public TempestTrident(JavaPlugin plugin) {
        super(plugin, "tempesttrident", "tempest_trident", "Tempest Trident", COLOR, Material.TRIDENT);
        this.plugin = plugin;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Prime your next throw"),
                Ability.of("Throw", "The trident spins around the player it hits for 3s, dealing 2.5 hearts of true damage in total"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was torn apart by <killer>'s <weapon>",
                "<killer> trapped <victim> in a tempest with the <weapon>",
                "<victim> was swept away by <killer>'s storm");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        TempestSpinEffect spin = new TempestSpinEffect(plugin, context.deaths(), key().getKey());
        context.onDisable(spin::removeAll);
        return new TempestTridentListener(context, this, spin);
    }
}
