package net.rose.customplugin.weapon.metalicmace;

import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MetalicMace extends CustomWeapon {

    private final JavaPlugin plugin;

    public MetalicMace(JavaPlugin plugin) {
        super(plugin, "metalicmace", "metalic_mace", "Metalic Mace", NamedTextColor.GRAY, Material.MACE);
        this.plugin = plugin;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Pull a player or mob in with a chain, or look at a block to chain yourself to it and pull yourself there"),
                Ability.of("Chain", "The pulled target can't jump or use wind charges for 3s"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        ChainEffects chains = new ChainEffects(plugin);
        context.onDisable(chains::shutdown);
        return new MetalicMaceListener(context, this, chains);
    }

    @Override
    protected Set<String> skippedEnchants() {
        return Set.of("fire_aspect"); // no fire aspect on the mace
    }

    @Override
    protected Map<String, Integer> enchantLevels() {
        return Map.of("wind_burst", 1); // wind burst I, not III
    }
}
