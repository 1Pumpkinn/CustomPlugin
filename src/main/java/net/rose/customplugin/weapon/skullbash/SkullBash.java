package net.rose.customplugin.weapon.skullbash;

import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class SkullBash extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xD8D2B8);

    public SkullBash(JavaPlugin plugin) {
        super(plugin, "skullbash", "skull_bash", "Skull Bash", COLOR, Material.SHIELD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Dash forward, knocking everyone you run into away without hurting them " +
                        "(Shift + Offhand to move the shield between your main hand and offhand)"),
                Ability.passive("Your helmet takes 20% less durability damage"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was shield-bashed to death by <killer>'s <weapon>",
                "<killer> ran <victim> over with <weapon>",
                "<victim> got their skull crushed by <killer>'s <weapon>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        SkullBashListener listener = new SkullBashListener(context, this);
        context.onDisable(listener::shutdown);
        return listener;
    }
}
