package net.rose.customPlugin.weapon.gridbreaker;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class Gridbreaker extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x1FF5FF);

    private final JavaPlugin plugin;

    public Gridbreaker(JavaPlugin plugin) {
        super(plugin, "gridbreaker", "gridbreaker", "Gridbreaker", COLOR, Material.NETHERITE_AXE);
        this.plugin = plugin;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Fire a zap that shocks and slows the first target hit"),
                Ability.of("Crouch + Offhand", "Release a shockwave that blasts nearby enemies away"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was short-circuited by <killer>'s <weapon>",
                "<killer> broke <victim>'s grid with the <weapon>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        GridEffects effects = new GridEffects(plugin, context.deaths(), key().getKey());
        context.onDisable(effects::removeAll);
        return new GridbreakerListener(context, this, effects);
    }

    @Override
    protected double meleeDamage() {
        return 10.0;
    }

    @Override
    protected double attackSpeed() {
        return 1.0;
    }
}
