package net.rose.customplugin.weapon.frostspear;

import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Set;

public final class FrostSpear extends CustomWeapon {

    private final FrostEffects frost;

    /** @param frost shared with the stun listener; owned by the plugin */
    public FrostSpear(JavaPlugin plugin, FrostEffects frost) {
        super(plugin, "frostspear", "frost_spear", "Frost Spear", NamedTextColor.AQUA, spearMaterial());
        this.frost = frost;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Dash in the direction you are looking, freezing any players in your path"),
                Ability.passive("Apply the powdered snow effect to any players you hit with the spear"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was frozen solid by <killer>'s <weapon>",
                "<killer> left <victim> out in the cold with the <weapon>",
                "<victim> shattered into ice shards courtesy of <killer>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        return new FrostSpearListener(context, this, frost);
    }

    @Override
    protected Set<String> skippedEnchants() {
        return Set.of("fire_aspect"); // never burns
    }

    /** Netherite spear (1.21.11+), else trident. */
    private static Material spearMaterial() {
        Material spear = Material.matchMaterial("NETHERITE_SPEAR");
        return spear != null ? spear : Material.TRIDENT;
    }
}
