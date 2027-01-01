package net.rose.customplugin.weapon.clouddagger;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** Netherite sword: F dashes, sneak + F knocks enemies back. */
public final class CloudDagger extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xBFE3FF);

    public CloudDagger(JavaPlugin plugin) {
        super(plugin, "clouddagger", "cloud_dagger", "Cloud Dagger", COLOR, Material.NETHERITE_SWORD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Dash forward, gaining Speed II for 5s when you land. Needs "
                        + CloudDaggerListener.DASH_HEADROOM + " blocks of room above you"),
                Ability.of("Shift + Offhand", "Blast everyone nearby away from you"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        CloudDaggerListener listener = new CloudDaggerListener(context, this);
        context.onDisable(listener::endAll);
        return listener;
    }
}
