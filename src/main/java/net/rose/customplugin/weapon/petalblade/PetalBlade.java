package net.rose.customplugin.weapon.petalblade;

import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class PetalBlade extends CustomWeapon {

    public static final TextColor PINK = TextColor.color(0xFF8FC8);

    private final JavaPlugin plugin;

    public PetalBlade(JavaPlugin plugin) {
        super(plugin, "petalblade", "petal_blade", "Petal Blade", PINK, Material.NETHERITE_SWORD);
        this.plugin = plugin;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Summon " + PetalEffect.PETAL_COUNT + " petals that circle you"),
                Ability.of("Right-click", "Shoot a petal, each dealing 1 heart of damage"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was cut down by <killer>'s <weapon>",
                "<killer> sent <victim> off in a flurry of petals",
                "<victim> wilted to <killer>'s <weapon>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        PetalEffect petals = new PetalEffect(plugin, context.deaths(), key().getKey());
        context.onDisable(petals::removeAll);
        return new PetalBladeListener(context, this, petals);
    }
}
