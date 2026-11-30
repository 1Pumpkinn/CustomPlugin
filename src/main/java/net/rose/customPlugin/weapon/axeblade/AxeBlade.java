package net.rose.customPlugin.weapon.axeblade;

import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Tool;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.set.RegistrySet;
import net.kyori.adventure.util.TriState;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.event.Listener;
import org.bukkit.block.BlockType;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * Axe Blade: a netherite axe underneath, so a hit disables the target's shield for 5 seconds and it chops logs and
 * wood fast, with its own model. It hits a little softer than a netherite axe (9 damage instead of 10, so a crit is about 2 hearts against armor,
 * where a netherite sword's is about 1.5) and swings as fast as a netherite sword (1.6
 * attacks per second instead of 1.0). It comes with the maximum Sharpness, Efficiency and the rest like every other
 * weapon, and can still be enchanted further. Its only extra is cobwebs, which break about as fast as they do for a
 * sword and drop string (see {@link #finish} and {@link AxeBladeListener}); everything else is vanilla axe behavior.
 */
public final class AxeBlade extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x33EBCB);

    /**
     * Mining speed on cobwebs, the same rule a sword has (15) but low enough that the weapon's Efficiency V, which is
     * added on top, still lands near a sword's break time instead of being instant. Raise or lower it to taste.
     */
    private static final float COBWEB_SPEED = 1.1f;

    /** Bump when the tool component changes: older copies get it once (see {@link #upgradeComponents}). */
    private static final int UPGRADE_VERSION = 1;

    /** Added to the player's 1 base damage. 8.0 makes 9 in total; was 9.0 (a netherite axe's 10) before the crit nerf. */
    private static final double DAMAGE_MODIFIER = 8.0;

    private final JavaPlugin plugin;

    public AxeBlade(JavaPlugin plugin) {
        super(plugin, "axeblade", "axe_blade", "Axe Blade", COLOR, Material.NETHERITE_AXE);
        this.plugin = plugin;
    }

    @Override
    protected void customize(ItemMeta meta) {
        // Setting any attribute modifier replaces the item's defaults, so the damage is restated (9 in total with the
        // player's 1, a netherite axe has 10), and the attack speed is a netherite sword's: 4.0 - 2.4 = 1.6 attacks per second.
        meta.addAttributeModifier(Attribute.ATTACK_DAMAGE, new AttributeModifier(
                new NamespacedKey(plugin, "axe_blade_damage"), DAMAGE_MODIFIER,
                AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        meta.addAttributeModifier(Attribute.ATTACK_SPEED, new AttributeModifier(
                new NamespacedKey(plugin, "axe_blade_speed"), -2.4,
                AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
    }

    @Override
    protected void finish(ItemStack item) {
        addCobwebRule(item);
    }

    @Override
    protected int upgradeVersion() {
        return UPGRADE_VERSION;
    }

    @Override
    protected void upgradeComponents(ItemStack stack) {
        addCobwebRule(stack);
    }

    /** Keeps everything the netherite axe's tool component already does and adds a cobweb rule in front of it. */
    private static void addCobwebRule(ItemStack item) {
        Tool base = item.getData(DataComponentTypes.TOOL);
        Tool.Builder tool = Tool.tool();
        tool.addRule(Tool.rule(RegistrySet.keySetFromValues(RegistryKey.BLOCK, List.of(BlockType.COBWEB)),
                COBWEB_SPEED, TriState.TRUE));
        if (base != null) {
            tool.defaultMiningSpeed(base.defaultMiningSpeed());
            tool.damagePerBlock(base.damagePerBlock());
            tool.addRules(base.rules());
        }
        item.setData(DataComponentTypes.TOOL, tool.build());
    }

    @Override
    public List<Ability> abilities() {
        return List.of(Ability.of("Axe Blade", "Axe properties with a sword's cooldown, and it breaks cobwebs like a sword"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        return new AxeBladeListener(context, this);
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
