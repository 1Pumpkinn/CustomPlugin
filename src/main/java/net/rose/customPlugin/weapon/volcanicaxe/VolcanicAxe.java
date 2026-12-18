package net.rose.customPlugin.weapon.volcanicaxe;

import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class VolcanicAxe extends CustomWeapon {

    private final JavaPlugin plugin;
    private EruptionEffect eruption;
    private AxeSpinEffect spin;

    public VolcanicAxe(JavaPlugin plugin) {
        super(plugin, "volcanicaxe", "volcanic_axe", "Volcanic Axe", NamedTextColor.GOLD, Material.NETHERITE_AXE);
        this.plugin = plugin;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Look at a player or mob to erupt the ground beneath them"),
                Ability.of("Crouch + Offhand", "Spin an axe around you, burning anyone it hits"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was incinerated by <killer>'s <weapon>",
                "<killer> erupted <victim> into ash with the <weapon>",
                "<victim> got too close to <killer>'s volcano");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        this.eruption = new EruptionEffect(plugin, context.deaths(), key().getKey());
        this.spin = new AxeSpinEffect(plugin, context.deaths(), key().getKey());
        return new VolcanicAxeListener(context, this, eruption, spin);
    }

    @Override
    protected double meleeDamage() {
        return 10.0; // the netherite axe it is built on
    }

    /** Barely slower than a vanilla netherite axe (1.0 -> 0.95 attacks/s). */
    @Override
    protected double attackSpeed() {
        return 0.95;
    }

    @Override
    public void onDisable() {
        if (eruption != null) eruption.removeAll();
        if (spin != null) spin.removeAll();
    }

    @Override
    public int defaultTier() {
        return 2;
    }

    @Override
    public int defaultPrice() {
        return 48;
    }
}
