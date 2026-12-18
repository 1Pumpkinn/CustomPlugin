package net.rose.customPlugin.weapon.santaboots;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Equippable;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.util.ArmorDurability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.ShopCategory;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Set;

/**
 * The Santa Boots, diamond boots (diamond armor stats) that wear the pack's {@code customplugin:santa} equipment
 * model. While they are worn they leave a small black trail of dust behind the wearer; an enemy who walks on it is
 * blinded (see {@link SantaBootsListener}).
 */
public final class SantaBoots extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xD42426);
    public static final Key ASSET_ID = Key.key("customplugin", "santa");

    /** How long a patch of dust stays on the ground. */
    public static final int TRAIL_SECONDS = 8;
    /** How long an enemy is blinded for after stepping on it. */
    public static final int DARKNESS_SECONDS = 3;
    /** How many patches one wearer can have on the ground at once. */
    public static final int MAX_TRAIL_POINTS = 40;

    public SantaBoots(JavaPlugin plugin) {
        super(plugin, "santaboots", "santa_boots", "Santa Boots", COLOR, Material.DIAMOND_BOOTS);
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

    /** The boots are on the player's feet (they may still be disabled by the weapon limit). */
    public boolean isWorn(Player player) {
        return isWeapon(player.getInventory().getBoots());
    }

    @Override
    public ShopCategory shopCategory() {
        return ShopCategory.ARMOR;
    }

    /** Not sold in the armor shop. */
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
    public int defaultTier() {
        return 2;
    }

    @Override
    public int defaultPrice() {
        return 32;
    }

    /** One point per piece (the full set is cheaper, see weapon-limit.sets). */
    @Override
    public int defaultPoints() {
        return 1;
    }
}
