package net.rose.customplugin.weapon.rapier;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** A slim netherite sword: it keeps the base item's damage and speed, with a reach boost and a chance to double hit. */
public final class Rapier extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xC9D6DF);

    public Rapier(JavaPlugin plugin) {
        super(plugin, "rapier", "rapier", "Rapier", COLOR, Material.NETHERITE_SWORD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Gain 1 block of extra reach for 10s"),
                Ability.passive("Sprint hits have a 5% chance to hit twice"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was run through by <killer>'s <weapon>",
                "<killer> skewered <victim> with the <weapon>",
                "<victim> was pierced a dozen times by <killer>'s <weapon>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        RapierListener listener = new RapierListener(context, this);
        context.onDisable(listener::endAll);
        return listener;
    }
}
