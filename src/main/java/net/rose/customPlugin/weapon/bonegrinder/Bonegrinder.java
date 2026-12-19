package net.rose.customPlugin.weapon.bonegrinder;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.registry.Legendaries;
import net.rose.customPlugin.weapon.crimsondaggers.OffhandBlade;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Set;

/**
 * The Bonegrinder: a chainsaw. It needs both hands, so the offhand item is disabled while it is in the main hand.
 * Holding right-click spins the chain, and once it has started up it shreds everything in front of the player, see
 * {@link ChainSpin}. It is not an ability, so there is no cooldown. The hold and the offhand rules are in
 * {@link BonegrinderListener}.
 *
 * <p>While the saw is in the main hand the offhand item is hidden the way the Crimson Daggers hide it: it is swapped
 * for an invisible placeholder that can't be used or moved, and given back when the saw is put away, see
 * {@link OffhandBlade}.
 */
public final class Bonegrinder extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xD9D3C3);

    private final Legendaries legendaries;
    private ChainSpin chain;
    private OffhandBlade offhandLock;

    public Bonegrinder(JavaPlugin plugin, Legendaries legendaries) {
        super(plugin, "bonegrinder", "bonegrinder", "Bonegrinder", COLOR, Material.NETHERITE_SWORD);
        this.legendaries = legendaries;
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
                Ability.passive("Needs both hands: your offhand item is hidden (custom weapons too, and they still count for the weapon limit) and can't be used while you hold it"));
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
        // A flint with an empty item model (customplugin:bonegrinder_offhand in the pack): nothing to see, nothing to use.
        this.offhandLock = new OffhandBlade(context.plugin(), "bonegrinder_offhand", "bonegrinder_hidden", Material.FLINT,
                Component.text("Bonegrinder", COLOR).decoration(TextDecoration.ITALIC, false),
                Component.text("Both hands are on the saw", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        BonegrinderListener listener = new BonegrinderListener(context, this, chain, offhandLock);
        // Everything in the offhand is hidden, custom weapons too. A hidden weapon is remembered by the placeholder
        // (it carries the weapon's id) and still counts for the weapon limit until it is given back, or dropped on death.
        NamespacedKey coverTag = new NamespacedKey(context.plugin(), "bonegrinder_hidden_weapon");
        legendaries.registerCoverTag(coverTag);
        offhandLock.countHiddenAs(coverTag, stack -> {
            Legendaries.WeaponInfo weapon = legendaries.identifyCounted(stack);
            return weapon == null ? null : weapon.id();
        });
        offhandLock.start(listener::usesBothHands, stack -> false);
        return listener;
    }

    @Override
    public void onDisable() {
        if (chain != null) chain.removeAll();
        if (offhandLock != null) offhandLock.removeAll();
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
