package net.rose.customplugin.weapon.titanaxe;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** A heavy netherite axe: it keeps the base item's damage and speed, and three crits in a row turn its user into a titan. */
public final class TitanAxe extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x9AA0A6);

    public TitanAxe(JavaPlugin plugin) {
        super(plugin, "titanaxe", "titan_axe", "Titan Axe", COLOR, Material.NETHERITE_AXE);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(Ability.passive("Land 3 critical hits in a row on the same target to become a titan for 20s: "
                + "double size and double hearts (120s cooldown)"));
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
        TitanAxeListener listener = new TitanAxeListener(context, this);
        context.onDisable(listener::endAll);
        return listener;
    }
}
