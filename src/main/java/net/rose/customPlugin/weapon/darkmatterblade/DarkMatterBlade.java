package net.rose.customPlugin.weapon.darkmatterblade;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class DarkMatterBlade extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x7B3FC4);

    private DarkMatterBladeListener listener;

    public DarkMatterBlade(JavaPlugin plugin) {
        super(plugin, "darkmatterblade", "dark_matter_blade", "Dark Matter Blade", COLOR, Material.NETHERITE_SWORD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Turn into black matter for " + DarkMatterBladeListener.FORM_SECONDS
                        + " seconds: you can fly and pulse an AOE around you every second, dealing less damage the further a target is from you"),
                Ability.passive("Landing the final hit on a player spawns a big dark explosion that damages everyone nearby, less the further they are from the centre"));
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
        listener = new DarkMatterBladeListener(context, this);
        return listener;
    }

    @Override
    public void onDisable() {
        if (listener != null) listener.shutdown();
    }

    @Override
    public int defaultTier() {
        return 2;
    }

    @Override
    public int defaultPrice() {
        return 16;
    }
}
