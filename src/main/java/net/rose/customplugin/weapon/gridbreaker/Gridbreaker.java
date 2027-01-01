package net.rose.customplugin.weapon.gridbreaker;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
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
                Ability.offhand("Leap, hang in the air, then launch where you look and release a shockwave. "
                        + "Hitting a player with the inner ring dashes again, higher each time, up to 3 dashes; "
                        + "the outer ring only damages. Needs " + GridEffects.HEADROOM + " blocks of room above you"));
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
