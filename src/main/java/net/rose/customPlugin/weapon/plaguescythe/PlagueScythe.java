package net.rose.customPlugin.weapon.plaguescythe;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class PlagueScythe extends CustomWeapon {

    public static final TextColor PLAGUE = TextColor.color(0x6BBF2A);

    private final JavaPlugin plugin;
    private PlagueTether tether;

    public PlagueScythe(JavaPlugin plugin) {
        super(plugin, "plaguescythe", "plague_scythe", "Plague Scythe", PLAGUE, Material.NETHERITE_SWORD);
        this.plugin = plugin;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(Ability.offhand("Tether the nearest player for " + PlagueTether.DURATION_TICKS / 20
                + "s: they can't get more than " + (int) PlagueTether.LEASH + " blocks away from you and are poisoned ("
                + PlagueScytheListener.COOLDOWN_MS / 1000 + "s cooldown)"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        this.tether = new PlagueTether(plugin);
        return new PlagueScytheListener(context, this, tether);
    }

    /** Ends every tether that is still going. */
    @Override
    public void onDisable() {
        if (tether != null) tether.endAll();
    }

    @Override
    public int defaultTier() {
        return 3;
    }

    @Override
    public int defaultPrice() {
        return 16;
    }
}
