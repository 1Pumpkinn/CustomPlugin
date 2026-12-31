package net.rose.customplugin.weapon.santachestplate;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Equippable;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.util.ArmorDurability;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Set;

/** Diamond chestplate that prevents death once every {@value #COOLDOWN_SECONDS}s ({@link SantaChestplateListener}). */
public final class SantaChestplate extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xD42426);
    public static final Key ASSET_ID = Key.key("customplugin", "santa");

    /** Time between saves. */
    public static final int COOLDOWN_SECONDS = 480;
    /** Health after a save (5 hearts). */
    public static final double SAVED_HEALTH = 10.0;

    /** Storm radius. */
    public static final double STORM_RADIUS = 10.0;
    /** Storm duration. */
    public static final int STORM_SECONDS = 6;
    /** True damage per second (1 heart). */
    public static final double STORM_DAMAGE = 2.0;

    public SantaChestplate(JavaPlugin plugin) {
        super(plugin, "santachestplate", "santa_chestplate", "Santa Chestplate", COLOR, Material.DIAMOND_CHESTPLATE);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.of("Santa's Last Gift",
                "When worn, a killing blow instead leaves you on 5 hearts and causes a snowstorm that deals damage "
                        + "to players for " + STORM_SECONDS + " seconds. " + COOLDOWN_SECONDS + "s cooldown"));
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

    /** Worn (may still be weapon-limit disabled). */
    public boolean isWorn(Player player) {
        return isWeapon(player.getInventory().getChestplate());
    }
}
