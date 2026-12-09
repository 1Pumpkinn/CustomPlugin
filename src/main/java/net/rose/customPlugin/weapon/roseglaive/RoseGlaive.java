package net.rose.customPlugin.weapon.roseglaive;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * The Rose Glaive: a netherite spear wrapped in crimson thorns. Offhand (F) is the Thorn Sweep, a wide horizontal
 * swing that releases a crescent of thorns; the passive sometimes roots whoever it stabs. Both are in
 * {@link RoseGlaiveListener}; the root itself is {@link RootEffect}.
 */
public final class RoseGlaive extends CustomWeapon {

    public static final TextColor CRIMSON = TextColor.color(0xA3162D);

    private RootEffect root;

    public RoseGlaive(JavaPlugin plugin) {
        super(plugin, "roseglaive", "rose_glaive", "Rose Glaive", CRIMSON, spearMaterial());
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("A swing that releases blood thorns " +
                        "that deals 3 hearts to everything it hits"),
                Ability.passive("Hitting a player has a chance to root them for 2s"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was torn apart by <killer>'s <weapon>",
                "<killer> left <victim> tangled in thorns with the <weapon>",
                "<victim> bled out among the roses of <killer>'s <weapon>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        this.root = new RootEffect(context.plugin());
        return new RoseGlaiveListener(context, this, root);
    }

    @Override
    public void onDisable() {
        if (root != null) root.shutdown();
    }

    @Override
    public int defaultTier() {
        return 2;
    }

    @Override
    public int defaultPrice() {
        return 40;
    }

    /** Netherite spear (1.21.11+), falling back to a trident on versions without spears. */
    private static Material spearMaterial() {
        Material spear = Material.matchMaterial("NETHERITE_SPEAR");
        return spear != null ? spear : Material.TRIDENT;
    }
}
