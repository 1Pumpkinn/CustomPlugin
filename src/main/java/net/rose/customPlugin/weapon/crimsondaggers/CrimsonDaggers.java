package net.rose.customPlugin.weapon.crimsondaggers;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * The Crimson Daggers: a pair of blades that swing much faster than a sword but hit for less. Offhand (F) makes the
 * target bleed, sneaking + offhand unleashes a barrage of slashes. The abilities are in {@link CrimsonDaggersListener}.
 */
public final class CrimsonDaggers extends CustomWeapon {

    public static final TextColor BLOOD = TextColor.color(0xC4202E);

    private BleedEffect bleed;
    private FlurryEffect flurry;
    private OffhandBlade offhandBlade;

    public CrimsonDaggers(JavaPlugin plugin) {
        super(plugin, "crimsondaggers", "crimson_daggers", "Crimson Daggers", BLOOD, Material.NETHERITE_SWORD);
    }

    /** 3 in total with the player's base 1 (a netherite sword is 8), before Sharpness. */
    @Override
    protected double meleeDamage() {
        return CrimsonDaggersListener.MELEE_DAMAGE;
    }

    /** Almost twice a sword's 1.6 attacks per second. */
    @Override
    protected double attackSpeed() {
        return 3.0;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.passive("Two blades: much faster swings, lower damage per hit"),
                Ability.offhand("Apply bleeding to a player they bleed for 6s (15s cooldown)"),
                Ability.of("Sneak + Offhand", "A barrage of 10 rapid slashes (30s cooldown)"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> bled out from <killer>'s <weapon>",
                "<killer> cut <victim> to ribbons with the <weapon>",
                "<victim> was carved up by <killer>'s <weapon>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        this.bleed = new BleedEffect(context.plugin(), context.deaths(), this);
        this.flurry = new FlurryEffect(context.plugin(), context.deaths(), this);
        this.offhandBlade = new OffhandBlade(context.plugin());
        CrimsonDaggersListener listener = new CrimsonDaggersListener(context, this, bleed, flurry, offhandBlade);
        offhandBlade.start(listener::wantsBlade);
        return listener;
    }

    @Override
    public void onDisable() {
        if (bleed != null) bleed.removeAll();
        if (flurry != null) flurry.removeAll();
        if (offhandBlade != null) offhandBlade.removeAll();
    }

    @Override
    public int defaultTier() {
        return 3;
    }

    @Override
    public int defaultPrice() {
        return 8;
    }
}
