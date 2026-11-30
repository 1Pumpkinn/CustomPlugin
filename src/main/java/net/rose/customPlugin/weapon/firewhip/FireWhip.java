package net.rose.customPlugin.weapon.firewhip;

import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** A sword whose right-click cracks a long line of fire that deals 2 hearts of true damage to what it hits. */
public final class FireWhip extends CustomWeapon {

    public static final TextColor ORANGE = TextColor.color(0xFF8A1F);

    public FireWhip(JavaPlugin plugin) {
        super(plugin, "firewhip", "fire_whip", "Fire Whip", ORANGE, Material.NETHERITE_SWORD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(Ability.of("Right-click",
                "Crack the whip: a long line of fire that deals 2 hearts of true damage to everything it hits"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was lashed to ash by <killer>'s <weapon>",
                "<killer> cracked the <weapon> and <victim> went up in flames",
                "<victim> felt the sting of <killer>'s <weapon>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        return new FireWhipListener(context, this, new WhipLash(context.deaths(), key().getKey()));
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
