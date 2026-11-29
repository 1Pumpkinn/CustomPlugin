package net.rose.customPlugin.item.shield;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.listener.shield.SkullBashListener;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class SkullBash extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xD8D2B8);

    private SkullBashListener listener;

    public SkullBash(JavaPlugin plugin) {
        super(plugin, "skullbash", "skull_bash", "Skull Bash", COLOR, Material.SHIELD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Dash forward, knocking everyone you run into away and hurting them (works from the offhand too: tap F 3 times there to move it back to your main hand)"),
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
        this.listener = new SkullBashListener(context, this);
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
        return 40;
    }
}
