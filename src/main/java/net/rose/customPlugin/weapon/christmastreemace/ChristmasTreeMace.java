package net.rose.customPlugin.weapon.christmastreemace;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import org.bukkit.Material;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** The day 25 advent calendar reward. It has no abilities or passives. */
public final class ChristmasTreeMace extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x1BBE55);

    public ChristmasTreeMace(JavaPlugin plugin) {
        super(plugin, "christmastreemace", "christmas_tree_mace", "Christmas Tree Mace", COLOR, Material.MACE);
    }

    @Override
    public List<Ability> abilities() {
        return List.of();
    }

    @Override
    public boolean soldInShop() {
        return false;
    }

    @Override
    public boolean limited() {
        return true;
    }

    @Override
    public boolean namedRewardAllowed() {
        return false;
    }

    @Override
    protected Set<String> skippedEnchants() {
        return Set.of("fire_aspect");
    }

    @Override
    protected Map<String, Integer> enchantLevels() {
        return Map.of("wind_burst", 1);
    }

    @Override
    public int defaultTier() {
        return 1;
    }
}
