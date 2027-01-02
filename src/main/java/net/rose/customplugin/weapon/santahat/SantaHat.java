package net.rose.customplugin.weapon.santahat;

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

/** Diamond helmet: crouching players and mannequins within {@value #RADIUS} blocks glow red. */
public final class SantaHat extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xD42426);
    public static final Key ASSET_ID = Key.key("customplugin", "santa");
    public static final int RADIUS = 20;

    public SantaHat(JavaPlugin plugin) {
        super(plugin, "santahat", "santa_hat", "Santa Hat", COLOR, Material.DIAMOND_HELMET);
    }

    @Override
    public boolean hasCooldown() {
        return false;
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

    /** Worn (may still be weapon-limit disabled). */
    public boolean isWorn(Player player) {
        return isWeapon(player.getInventory().getHelmet());
    }
}
