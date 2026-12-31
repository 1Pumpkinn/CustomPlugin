package net.rose.customplugin.weapon.zeusdisc;

import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class ZeusDisc extends CustomWeapon {

    private final JavaPlugin plugin;

    public ZeusDisc(JavaPlugin plugin) {
        // Disc sprite, no resource pack needed.
        super(plugin, "zeusdisc", "zeus_disc", "Zeus Disc", NamedTextColor.YELLOW, Material.MUSIC_DISC_13);
        this.plugin = plugin;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.of("Right-click", "Throw the disc. It ricochets off walls and flies back to you"),
                Ability.offhand("Your next throw strikes everyone with lightning, doing 2 hearts"),
                Ability.passive("When the disc hits a player that is near another player, chain lightning is dealt to both players"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was struck down by <killer>'s <weapon>",
                "<killer> smote <victim> with the <weapon>",
                "<victim> was fried by <killer>'s lightning");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        ZeusDiscListener listener = new ZeusDiscListener(context, this, new ZeusLightning(plugin, context.deaths(), key().getKey()));
        context.onDisable(listener::shutdown);
        return listener;
    }

    @Override
    protected boolean maxEnchanted() {
        return false; // no enchantments
    }

    @Override
    protected void customizeMeta(ItemMeta meta) {
        meta.setEnchantmentGlintOverride(false); // no glint
    }

    @Override
    protected void finishItem(ItemStack item) {
        // no jukebox or disc tooltip
        item.unsetData(DataComponentTypes.JUKEBOX_PLAYABLE);
    }
}
