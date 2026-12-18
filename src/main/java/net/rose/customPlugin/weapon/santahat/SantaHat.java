package net.rose.customPlugin.weapon.santahat;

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
 * The Santa Hat, a diamond helmet (diamond armor stats). While it is worn, every player or mannequin that crouches within {@value #RADIUS} blocks glows red
 * (see {@link SantaHatListener}). It wears the pack's {@code customplugin:santa} equipment model, whose layers also
 * hold the rest of the Santa outfit for later.
 */
public final class SantaHat extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xD42426);
    public static final Key ASSET_ID = Key.key("customplugin", "santa");
    public static final int RADIUS = 20;

    public SantaHat(JavaPlugin plugin) {
        super(plugin, "santahat", "santa_hat", "Santa Hat", COLOR, Material.DIAMOND_HELMET);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(Ability.of("Santa Sees You",
                "While worn, players and mannequins within " + RADIUS + " blocks of you glow red when they crouch"));
    }

    @Override
    protected Set<String> skippedEnchants() {
        return Set.of("thorns");
    }


    @Override
    protected Integer maxDurability() {
        return ArmorDurability.forSlot(EquipmentSlot.HEAD);
    }

    @Override
    protected void finishItem(ItemStack item) {
        item.setData(DataComponentTypes.EQUIPPABLE, Equippable.equippable(EquipmentSlot.HEAD).assetId(ASSET_ID).build());
    }

    /** The hat is on the player's head (it may still be disabled by the weapon limit). */
    public boolean isWorn(Player player) {
        return isWeapon(player.getInventory().getHelmet());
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
