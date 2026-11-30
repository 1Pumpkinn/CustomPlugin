package net.rose.customPlugin.weapon.soultotem;

import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class SoulTotem extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x4FD6E0);

    private SoulTotemListener listener;

    public SoulTotem(JavaPlugin plugin) {
        super(plugin, "soultotem", "soul_totem", "Soul Totem", COLOR, Material.TOTEM_OF_UNDYING);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.passive("Works like a Totem of Undying: when you would die while holding it, it pops, saves you and is used up"),
                Ability.passive("Each player you kill gives you half a heart, up to 15 hearts in total (lost when you die)"),
                Ability.offhand("Players near you lose 1 heart each, you gain 1 heart per player, for 30 seconds"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        this.listener = new SoulTotemListener(context, this);
        return listener;
    }

    @Override
    protected boolean maxEnchanted() {
        return false;
    }

    @Override
    protected void customize(ItemMeta meta) {
        meta.setMaxStackSize(1);
    }

    // No finish() override: the item keeps the totem's own death protection, so when its holder would die while
    // holding it (main hand or offhand) it pops like a normal Totem of Undying and is used up.

    /** 1: copies made while it never popped had the death protection removed; give it back. */
    @Override
    protected int upgradeVersion() {
        return 1;
    }

    @Override
    protected void upgradeComponents(ItemStack stack) {
        stack.resetData(DataComponentTypes.DEATH_PROTECTION);
    }

    @Override
    public void onDisable() {
        if (listener != null) listener.shutdown();
    }

    /** The Mimic Wand can't copy it: it is used up when it pops and its kill hearts stay on the player. */
    @Override
    public boolean mimickable() {
        return false;
    }

    @Override
    public int defaultTier() {
        return 1;
    }

    @Override
    public int defaultPrice() {
        return 64;
    }
}
