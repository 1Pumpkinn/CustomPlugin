package net.rose.customPlugin.weapon.krampusfork;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * The Krampus Fork: a trident with its own model ({@code customplugin:krampus_fork}). Its abilities are in
 * {@link KrampusForkListener}; the hotbar locks it hands out are kept by {@link HotbarLocks}; a thrown fork is drawn
 * with its own model by {@link KrampusForkVisual}.
 */
public final class KrampusFork extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xB3261E);

    /** How long the locked hotbar item stays unusable. */
    public static final int LOCK_SECONDS = 8;
    /** Durability every worn armor piece of a target loses on top of what the hit already cost. */
    public static final int EXTRA_ARMOR_WEAR = 3;

    private HotbarLocks locks;
    private KrampusForkVisual visual;

    public KrampusFork(JavaPlugin plugin) {
        super(plugin, "krampusfork", "krampus_fork", "Krampus Fork", COLOR, Material.TRIDENT);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Prime your next hit: it locks one random item in the target's hotbar for "
                        + LOCK_SECONDS + "s, so they can't use it"),
                Ability.passive("Hits drain " + EXTRA_ARMOR_WEAR + " extra durability from every piece of the target's armor"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        locks = new HotbarLocks(context.plugin());
        visual = new KrampusForkVisual(context.plugin());
        return new KrampusForkListener(context, this, locks, visual);
    }

    @Override
    public void onDisable() {
        if (locks != null) locks.shutdown();
        if (visual != null) visual.removeAll();
    }

    /** A Christmas weapon: never sold. */
    @Override
    public boolean soldInShop() {
        return false;
    }

    /** Only named rewards (the advent calendar, /weapon) give it out: no random reward (events, contracts, fishing) can pick it. */
    @Override
    public boolean limited() {
        return true;
    }

    @Override
    public int defaultTier() {
        return 3;
    }

    @Override
    public int defaultPrice() {
        return 20;
    }
}
