package net.rose.customplugin.weapon.axeblade;

import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Tool;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.set.RegistrySet;
import net.kyori.adventure.util.TriState;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.block.BlockType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * Netherite axe with sword attack speed and slightly less damage. Keeps axe features (shield disable,
 * wood chopping) and also breaks cobwebs like a sword.
 */
public final class AxeBlade extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x33EBCB);

    /** Lower than a sword's 15 because Efficiency V adds on top. */
    private static final float COBWEB_SPEED = 1.1f;

    /** Bump when the tool component changes so old copies update. */
    private static final int UPGRADE_VERSION = 1;

    public AxeBlade(JavaPlugin plugin) {
        super(plugin, "axeblade", "axe_blade", "Axe Blade", COLOR, Material.NETHERITE_AXE);
    }

    /** 9 with the player's base 1 (netherite axe is 10). */
    @Override
    protected double meleeDamage() {
        return 9.0;
    }

    /** Netherite sword speed. */
    @Override
    protected double attackSpeed() {
        return 1.6;
    }

    @Override
    protected void finishItem(ItemStack item) {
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

    /** Adds a cobweb rule ahead of the axe's existing tool rules. */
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
    public boolean hasCooldown() {
        return false;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(Ability.of("Axe Blade", "Axe properties with a sword's cooldown"));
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
}
