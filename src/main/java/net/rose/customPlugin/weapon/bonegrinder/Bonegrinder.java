package net.rose.customPlugin.weapon.bonegrinder;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Set;

/**
 * The Bonegrinder: a chainsaw. It needs both hands, so the offhand item is disabled while it is in the main hand.
 * Holding right-click spins the chain, and once it has started up it shreds everything in front of the player, see
 * {@link ChainSpin}. It is not an ability, so there is no cooldown. The hold and the offhand rules are in
 * {@link BonegrinderListener}.
 */
public final class Bonegrinder extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xD9D3C3);

    private ChainSpin chain;

    public Bonegrinder(JavaPlugin plugin) {
        super(plugin, "bonegrinder", "bonegrinder", "Bonegrinder", COLOR, Material.NETHERITE_SWORD);
    }

    /** The saw does the work: swinging it is a clumsy bash. */
    @Override
    protected double meleeDamage() {
        return 3.0;
    }

    @Override
    protected double attackSpeed() {
        return 1.0;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.of("Hold Right Click", "After a " + ChainSpin.STARTUP_TICKS / 20 + "s startup the chain spins and "
                        + "shreds everything within " + (int) ChainSpin.RANGE + " blocks in front of you for "
                        + "half a heart a second"),
                Ability.passive("Needs both hands: your offhand item is disabled while you hold it"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was ground to bone meal by <killer>'s <weapon>",
                "<killer> shredded <victim> with the <weapon>",
                "<victim> got chewed up by <killer>'s <weapon>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        this.chain = new ChainSpin(context.plugin(), context.deaths(), context.offhand(), this);
        return new BonegrinderListener(context, this, chain);
    }

    @Override
    public void onDisable() {
        if (chain != null) chain.removeAll();
    }

    /** Sharpness (and Smite and Bane of Arthropods, which fill in for it), knockback and the like would turn the clumsy bash into the weapon; the chain is the weapon. */
    @Override
    protected Set<String> skippedEnchants() {
        return Set.of("sharpness", "smite", "bane_of_arthropods", "knockback", "fire_aspect", "sweeping_edge");
    }

    /** The Mimic Wand can't copy a weapon whose whole use is holding the button. */
    @Override
    public boolean mimickable() {
        return false;
    }
}
