package net.rose.customPlugin.weapon.axeblade;

import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * Axe Blade: a netherite axe underneath, so a hit disables the target's shield for 5 seconds and it chops logs and
 * wood fast, with its own model. It hits as hard as a netherite axe but swings as fast as a netherite sword (1.6
 * attacks per second instead of 1.0). It comes with the maximum Sharpness, Efficiency and the rest like every other
 * weapon, and can still be enchanted further. It has no listener: every ability is vanilla axe behavior.
 */
public final class AxeBlade extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x33EBCB);

    private final JavaPlugin plugin;

    public AxeBlade(JavaPlugin plugin) {
        super(plugin, "axeblade", "axe_blade", "Axe Blade", COLOR, Material.NETHERITE_AXE);
        this.plugin = plugin;
    }

    @Override
    protected void customize(ItemMeta meta) {
        // Setting any attribute modifier replaces the item's defaults, so the netherite axe's damage (10 in total with
        // the player's 1) is restated, and the attack speed is a netherite sword's: 4.0 - 2.4 = 1.6 attacks per second.
        meta.addAttributeModifier(Attribute.ATTACK_DAMAGE, new AttributeModifier(
                new NamespacedKey(plugin, "axe_blade_damage"), 9.0,
                AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        meta.addAttributeModifier(Attribute.ATTACK_SPEED, new AttributeModifier(
                new NamespacedKey(plugin, "axe_blade_speed"), -2.4,
                AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
    }

    @Override
    public List<Ability> abilities() {
        return List.of(Ability.of("Axe Blade", "Axe properties with a sword's cooldown"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was cleaved in two by <killer>'s <weapon>",
                "<killer> chopped <victim> down with the <weapon>",
                "<victim> split like timber under <killer>'s <weapon>");
    }

    @Override
    public int defaultTier() {
        return 3;
    }

    @Override
    public int defaultPrice() {
        return 16;
    }
}
