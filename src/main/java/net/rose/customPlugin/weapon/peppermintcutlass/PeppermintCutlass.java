package net.rose.customPlugin.weapon.peppermintcutlass;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * The Peppermint Cutlass: a netherite sword with its own model ({@code customplugin:peppermint_cutlass}).
 * Its abilities are in {@link PeppermintCutlassListener}.
 */
public final class PeppermintCutlass extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xE8334A);

    public PeppermintCutlass(JavaPlugin plugin) {
        super(plugin, "peppermintcutlass", "peppermint_cutlass", "Peppermint Cutlass", COLOR, Material.NETHERITE_SWORD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Sugar Rush: Speed II and Regeneration II for 5s"),
                Ability.passive("Hits chill the target with Slowness I for 3s"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was sliced up by <killer>'s <weapon>",
                "<killer> gave <victim> a bitter taste of the <weapon>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        return new PeppermintCutlassListener(context, this);
    }

    @Override
    public int defaultTier() {
        return 3;
    }

    /** A Christmas weapon: never sold. */
    @Override
    public boolean soldInShop() {
        return false;
    }

    /** Only the advent calendar gives it out: no random reward (events, contracts, fishing) can pick it. */
    @Override
    public boolean limited() {
        return true;
    }

    @Override
    public int defaultPrice() {
        return 16;
    }
}
