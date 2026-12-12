package net.rose.customPlugin.weapon.rapier;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** A slim netherite sword: it keeps the base item's damage and speed, and its one ability is a flurry of stabs. */
public final class Rapier extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xC9D6DF);

    public Rapier(JavaPlugin plugin) {
        super(plugin, "rapier", "rapier", "Rapier", COLOR, Material.NETHERITE_SWORD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Flurry: stab the target in front of you 3 times in quick succession, " +
                        "1 heart of true damage each (3 hearts total). Each stab and each normal hit has a 5% chance to hit twice"));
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
        return new RapierListener(context, this);
    }

    @Override
    public int defaultTier() {
        return 2;
    }

    @Override
    public int defaultPrice() {
        return 24;
    }
}
