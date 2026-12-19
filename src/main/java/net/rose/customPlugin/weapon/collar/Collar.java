package net.rose.customPlugin.weapon.collar;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * The Leash: an admin weapon. You hold a leash; right-click a player (or mob) to put a collar on them and leash them,
 * shift + right-click to tug them towards you, right-click again to pet them and F to let go (see {@link CollarListener}). The victim is the one who wears the
 * collar. It is only ever given out by {@code /weapon leash}: it is not in any shop, can't be fished up, and is not a
 * random event or contract reward ({@link #soldInShop()} and {@link #limited()}).
 */
public final class Collar extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xC9A24B);

    /** The item model of the collar the victim wears (customplugin:collar). The held item uses customplugin:leash. */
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
                Ability.offhand("Press F to let go of them"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        this.listener = new CollarListener(context, this);
        return listener;
    }

    /** A lead would stack; the leash never does. */
    @Override
    protected void customizeMeta(ItemMeta meta) {
        meta.setMaxStackSize(1);
    }

    /** The wearer's /mutecollar: true if the jingle is now muted, false if back on, null if they aren't leashed. */
    public Boolean toggleMute(Player player) {
        return listener == null ? null : listener.toggleMute(player);
    }

    @Override
    protected boolean maxEnchanted() {
        return false;
    }

    @Override
    public void onDisable() {
        if (listener != null) listener.shutdown();
    }

    @Override
    public int defaultTier() {
        return 3;
    }

    /** An admin weapon: it never uses up weapon points, so it can't disable the weapons a player really carries. */
    @Override
    public int defaultPoints() {
        return 0;
    }

    /** Never sold. */
    @Override
    public boolean soldInShop() {
        return false;
    }

    /** Only /weapon gives it out: no random reward (events, contracts, fishing) can pick it. */
    @Override
    public boolean limited() {
        return true;
    }
}
