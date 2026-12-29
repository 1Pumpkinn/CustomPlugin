package net.rose.customplugin.weapon.roseglaive;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * The Rose Glaive: a netherite spear wrapped in crimson thorns. Offhand (F) is the Thorn Sweep, a short horizontal
 * swipe that releases a crescent of thorns; the passives sometimes root whoever it stabs and prick its attackers. Both are in
 * {@link RoseGlaiveListener}; the root itself is {@link RootEffect}.
 */
public final class RoseGlaive extends CustomWeapon {

    public static final TextColor CRIMSON = TextColor.color(0xA3162D);

    public RoseGlaive(JavaPlugin plugin) {
        super(plugin, "roseglaive", "rose_glaive", "Rose Glaive", CRIMSON, spearMaterial());
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("A short swipe of blood thorns that deals 1 heart to everything it hits"),
                Ability.passive("Hitting a player has a chance to root them for 2s"),
                Ability.passive("Thorns: attackers may be hurt while you hold it"));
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
        RootEffect root = new RootEffect(context.plugin());
        context.onDisable(root::shutdown);
        return new RoseGlaiveListener(context, this, root);
    }

    /** Netherite spear (1.21.11+), falling back to a trident on versions without spears. */
    private static Material spearMaterial() {
        Material spear = Material.matchMaterial("NETHERITE_SPEAR");
        return spear != null ? spear : Material.TRIDENT;
    }
}
