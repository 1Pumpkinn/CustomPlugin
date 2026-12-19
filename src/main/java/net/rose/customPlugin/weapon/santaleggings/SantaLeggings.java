package net.rose.customPlugin.weapon.santaleggings;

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
 * The Santa Leggings, diamond leggings (diamond armor stats) that wear the pack's {@code customplugin:santa}
 * equipment model. While they are worn, double tapping a movement key (W, A, S or D) dashes the wearer
 * {@value #DASH_BLOCKS} blocks that way and leaves a cloud of smoke behind them, once every
 * {@value #COOLDOWN_SECONDS} seconds (see {@link SantaLeggingsListener}).
 */
public final class SantaLeggings extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xD42426);
    public static final Key ASSET_ID = Key.key("customplugin", "santa");

    /** How far the dash sends the wearer (it stops short of a wall). */
    public static final int DASH_BLOCKS = 5;
    /** The time between two dashes. */
    public static final int COOLDOWN_SECONDS = 45;

    public SantaLeggings(JavaPlugin plugin) {
        super(plugin, "santaleggings", "santa_leggings", "Santa Leggings", COLOR, Material.DIAMOND_LEGGINGS);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(Ability.of("Santa Dash",
                "While worn, double tap a movement key (W, A, S or D) to dash " + DASH_BLOCKS
                        + " blocks that way, leaving a cloud of smoke behind you. Every " + COOLDOWN_SECONDS
                        + " seconds"));
    }

    @Override
    protected Set<String> skippedEnchants() {
        return Set.of("thorns");
    }

    @Override
    protected Integer maxDurability() {
        return ArmorDurability.forSlot(EquipmentSlot.LEGS);
    }

    @Override
    protected void finishItem(ItemStack item) {
        item.setData(DataComponentTypes.EQUIPPABLE, Equippable.equippable(EquipmentSlot.LEGS).assetId(ASSET_ID).build());
    }

    /** The leggings are on the player's legs (they may still be disabled by the weapon limit). */
    public boolean isWorn(Player player) {
        return isWeapon(player.getInventory().getLeggings());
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

    /** Only the advent calendar (day 17) gives it out: no shop, contract, event or fishing reward can pick it. */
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
