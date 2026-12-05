package net.rose.customPlugin.weapon.unoreverseshield;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class UnoReverseShield extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xD62828);

    public UnoReverseShield(JavaPlugin plugin) {
        super(plugin, "unoreverseshield", "uno_reverse_shield", "Uno Reverse Shield", COLOR, Material.SHIELD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Set the health of the enemy you are looking at to however much health you have, needs 5+ hearts ("
                        + UnoReverseShieldListener.COOLDOWN_MS / 1000 + "s cooldown; double tap F to move the shield between your main hand and offhand)"),
                Ability.passive("While blocking, enemies who hit the shield take half the damage that hit would do to them, counting their own armor"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> got the Uno Reverse from <killer>'s <weapon>",
                "<killer> reversed <victim>'s hit with <weapon>",
                "<victim> was hit by their own attack, thanks to <killer>'s <weapon>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        return new UnoReverseShieldListener(context, this);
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
