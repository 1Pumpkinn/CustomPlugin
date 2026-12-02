package net.rose.customPlugin.weapon.titanaxe;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** A heavy netherite axe: it keeps the base item's damage and speed, and its one ability is a small slam. */
public final class TitanAxe extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x9AA0A6);

    public TitanAxe(JavaPlugin plugin) {
        super(plugin, "titanaxe", "titan_axe", "Titan Axe", COLOR, Material.NETHERITE_AXE);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Swing the axe down in front of you: a small explosion deals 2.5 hearts, " +
                        "but the impact gives you Slowness II"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was crushed by <killer>'s <weapon>",
                "<killer> blew <victim> away with the <weapon>",
                "<victim> was flattened by <killer>'s <weapon>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        return new TitanAxeListener(context, this);
    }

    @Override
    public int defaultTier() {
        return 2;
    }

    @Override
    public int defaultPrice() {
        return 32;
    }
}
