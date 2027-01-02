package net.rose.customplugin.weapon.santaboots;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Equippable;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.Ability;
import net.rose.customplugin.util.ArmorDurability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Set;

/** Diamond boots leaving a dust trail that blinds enemies ({@link SantaBootsListener}). */
public final class SantaBoots extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xD42426);
    public static final Key ASSET_ID = Key.key("customplugin", "santa");

    /** Patch lifetime. */
    public static final int TRAIL_SECONDS = 8;
    /** Blindness duration. */
    public static final int DARKNESS_SECONDS = 3;
    /** Max patches per wearer. */
    public static final int MAX_TRAIL_POINTS = 40;

    public SantaBoots(JavaPlugin plugin) {
        super(plugin, "santaboots", "santa_boots", "Santa Boots", COLOR, Material.DIAMOND_BOOTS);
    }

    @Override
    public boolean hasCooldown() {
        return false;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(Ability.of("Dusty Boots",
                "While worn, you leave a small black trail behind you Enemies who walk on it are blinded for "
                        + DARKNESS_SECONDS + " seconds"));
    }

    @Override
    protected Set<String> skippedEnchants() {
        return Set.of("thorns");
    }

    @Override
    protected Integer maxDurability() {
        return ArmorDurability.forSlot(EquipmentSlot.FEET);
    }

    @Override
    protected void finishItem(ItemStack item) {
        item.setData(DataComponentTypes.EQUIPPABLE, Equippable.equippable(EquipmentSlot.FEET).assetId(ASSET_ID).build());
    }

    /** Worn (may still be weapon-limit disabled). */
    public boolean isWorn(Player player) {
        return isWeapon(player.getInventory().getBoots());
    }
}
