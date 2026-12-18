package net.rose.customPlugin.weapon.santachestplate;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Equippable;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.ShopCategory;
import net.rose.customPlugin.util.ArmorDurability;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Set;

/**
 * The Santa Chestplate, a diamond chestplate (diamond armor stats) that wears the pack's {@code customplugin:santa}
 * equipment model. While it is worn, a killing blow does not kill the wearer, once every {@value #COOLDOWN_SECONDS}
 * seconds (see {@link SantaChestplateListener}).
 */
public final class SantaChestplate extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xD42426);
    public static final Key ASSET_ID = Key.key("customplugin", "santa");

    /** The time between two saves. */
    public static final int COOLDOWN_SECONDS = 480;
    /** The health the wearer is left on after a save (2 hearts). */
    public static final double SAVED_HEALTH = 4.0;

    /** How far the snow storm reaches. */
    public static final double STORM_RADIUS = 10.0;
    /** How long the snow storm lasts. */
    public static final int STORM_SECONDS = 6;
    /** True damage dealt once a second inside the storm (1.0 hearts). */
    public static final double STORM_DAMAGE = 2.0;

    public SantaChestplate(JavaPlugin plugin) {
        super(plugin, "santachestplate", "santa_chestplate", "Santa Chestplate", COLOR, Material.DIAMOND_CHESTPLATE);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(Ability.of("Santa's Last Gift",
                "While worn when killing blow leaves you on 2 hearts instead and unleashes a giant snow storm that damages "
                        + "everyone nearby for " + STORM_SECONDS + " seconds. Every " + COOLDOWN_SECONDS + " seconds"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was buried in <killer>'s snow storm",
                "<victim> didn't survive <killer>'s <weapon>",
                "<killer> gave <victim> a very white Christmas");
    }

    @Override
    protected Set<String> skippedEnchants() {
        return Set.of("thorns");
    }

    @Override
    protected Integer maxDurability() {
        return ArmorDurability.forSlot(EquipmentSlot.CHEST);
    }

    @Override
    protected void finishItem(ItemStack item) {
        item.setData(DataComponentTypes.EQUIPPABLE, Equippable.equippable(EquipmentSlot.CHEST).assetId(ASSET_ID).build());
    }

    /** The chestplate is on the player's chest (they may still be disabled by the weapon limit). */
    public boolean isWorn(Player player) {
        return isWeapon(player.getInventory().getChestplate());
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

    /** Limited like the other Santa pieces: no shop, contract, event or fishing reward can pick it. */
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
