package net.rose.customplugin.weapon.darkmatterblade;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class DarkMatterBlade extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x7B3FC4);

    public DarkMatterBlade(JavaPlugin plugin) {
        super(plugin, "darkmatterblade", "dark_matter_blade", "Dark Matter Blade", COLOR, Material.NETHERITE_SWORD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Turn into black matter for " + DarkMatterBladeListener.FORM_SECONDS
                        + " seconds you turn invisible and can fly"),
                Ability.passive("Landing the final hit on a player spawns a explosion that damages everyone nearby and less the further they are from the centre"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was swallowed by the dark matter of <killer>'s <weapon>",
                "<victim> was caught in the void blast of <killer>'s <weapon>",
                "<killer> collapsed <victim> into nothing with the <weapon>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        DarkMatterBladeListener listener = new DarkMatterBladeListener(context, this);
        context.onDisable(listener::shutdown);
        return listener;
    }
}
