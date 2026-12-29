package net.rose.customplugin.weapon.plaguescythe;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class PlagueScythe extends CustomWeapon {

    public static final TextColor PLAGUE = TextColor.color(0x6BBF2A);

    private final JavaPlugin plugin;

    public PlagueScythe(JavaPlugin plugin) {
        super(plugin, "plaguescythe", "plague_scythe", "Plague Scythe", PLAGUE, Material.NETHERITE_SWORD);
        this.plugin = plugin;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(Ability.offhand("Tether the nearest player for " + PlagueTether.DURATION_TICKS / 20
                + "s: they can't get more than " + (int) PlagueTether.LEASH + " blocks away from you and are poisoned"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        PlagueTether tether = new PlagueTether(plugin);
        context.onDisable(tether::endAll);
        return new PlagueScytheListener(context, this, tether);
    }

    /** Ends every tether that is still going. */
}
