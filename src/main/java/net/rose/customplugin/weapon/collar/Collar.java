package net.rose.customplugin.weapon.collar;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * Admin-only leash (see {@link CollarListener}). The holder gets the leash and the victim wears the collar.
 * Only obtainable with {@code /weapon leash}.
 */
public final class Collar extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xC9A24B);

    /** Item model of the worn collar. The held item uses customplugin:leash. */
    public static final String COLLAR_MODEL = "collar";

    private CollarListener listener;

    public Collar(JavaPlugin plugin) {
        super(plugin, "leash", "leash", "Leash", COLOR, Material.LEAD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.use("Right-click a player to put a collar on them and leash them. The leash can't be broken " +
                        "and they can't get far from you. They jingle when they move (the wearer can silence it with /mutecollar). Right-click them again to pet them"),
                Ability.use("Shift + right-click to tug the leash and yank them towards you"),
                Ability.offhand("Press Offhand to let go of them"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        this.listener = new CollarListener(context, this);
        context.onDisable(listener::shutdown);
        return listener;
    }

    /** Unlike a lead, the leash never stacks. */
    @Override
    protected void customizeMeta(ItemMeta meta) {
        meta.setMaxStackSize(1);
    }

    /** Toggles the jingle. True if now muted, false if unmuted, null if not leashed. */
    public Boolean toggleMute(Player player) {
        return listener == null ? null : listener.toggleMute(player);
    }

    @Override
    protected boolean maxEnchanted() {
        return false;
    }
}
