package net.rose.customPlugin.weapon.collar;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * The Collar: an admin weapon. Right-click a player (or mob) to leash them, shift + right-click to tug them towards
 * you (see {@link CollarListener}). It is only ever given out by {@code /weapon collar}: it is not in any shop, can't
 * be fished up, and is not a random event or contract reward ({@link #soldInShop()} and {@link #limited()}).
 */
public final class Collar extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xC9A24B);

    private CollarListener listener;

    public Collar(JavaPlugin plugin) {
        super(plugin, "collar", "collar", "Collar", COLOR, Material.STICK);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.use("Right-click a player to leash them. The leash can't be broken and they can't get " +
                        "far from you. Right-click them again to let go"),
                Ability.use("Shift + right-click to tug the leash and yank them towards you"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        this.listener = new CollarListener(context, this);
        return listener;
    }

    /** A stick would stack; the collar never does. */
    @Override
    protected void customize(ItemMeta meta) {
        meta.setMaxStackSize(1);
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
