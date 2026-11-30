package net.rose.customPlugin.item.disc;

import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.listener.disc.MagneticDiscListener;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** Magnetic Disc: thrown like the Zeus Disc; pulls what it hits towards you, and can glue several enemies together. */
public final class MagneticDisc extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xD43A3A);

    private MagneticDiscListener listener;

    public MagneticDisc(JavaPlugin plugin) {
        super(plugin, "magneticdisc", "magnetic_disc", "Magnetic Disc", COLOR, Material.MUSIC_DISC_BLOCKS);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.of("Right-click", "Throw the disc. It ricochets off walls and flies back to you"),
                Ability.offhand("Prime your next throw: if it hits several enemies (up to 6) they get stuck together (within 1 block of each other) for a few seconds"),
                Ability.passive("Enemies the disc hits are pulled towards you"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was pulled apart by <killer>'s <weapon>",
                "<killer> magnetized <victim> with the <weapon>",
                "<victim> got stuck to <killer>'s <weapon>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        this.listener = new MagneticDiscListener(context, this);
        return listener;
    }

    @Override
    protected boolean maxEnchanted() {
        return false; // the disc carries no enchantments
    }

    @Override
    protected void customize(ItemMeta meta) {
        meta.setEnchantmentGlintOverride(false);
        meta.setMaxStackSize(1);
    }

    @Override
    protected void finish(ItemStack item) {
        item.unsetData(DataComponentTypes.JUKEBOX_PLAYABLE); // no jukebox use, no "C418" tooltip line
    }

    @Override
    public void onDisable() {
        if (listener != null) listener.shutdown();
    }

    @Override
    public int defaultTier() {
        return 2;
    }

    @Override
    public int defaultPrice() {
        return 48;
    }
}
