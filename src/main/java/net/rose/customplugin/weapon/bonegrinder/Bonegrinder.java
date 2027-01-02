package net.rose.customplugin.weapon.bonegrinder;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.OffhandCover;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.api.registry.Customs;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * Two-handed chainsaw. Hold right-click to spin it ({@link ChainSpin}); no cooldown.
 *
 * <p>The offhand item is hidden while it's held ({@link OffhandCover}).
 */
public final class Bonegrinder extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xD9D3C3);

    public Bonegrinder(JavaPlugin plugin) {
        super(plugin, "bonegrinder", "bonegrinder", "Bonegrinder", COLOR, Material.NETHERITE_SWORD);
    }

    /** Low, because the chain is the real attack. */
    @Override
    protected double meleeDamage() {
        return 3.0;
    }

    @Override
    protected double attackSpeed() {
        return 1.6;
    }

    @Override
    public boolean hasCooldown() {
        return false;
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
        Customs customs = context.customs();
        // It has no cooldown, so revving the chain is what records it as used (prestige's shop weapons goal).
        ChainSpin chain = new ChainSpin(context.plugin(), context.deaths(), context.offhand(), this,
                player -> context.lastUsed().record(player, this, "bonegrinder"));
        // Invisible placeholder: a flint with an empty item model.
        OffhandCover offhandLock = new OffhandCover(context.plugin(), "bonegrinder_offhand", "bonegrinder_hidden", Material.FLINT,
                Component.text("Bonegrinder", COLOR).decoration(TextDecoration.ITALIC, false),
                Component.text("Both hands are on the saw", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        BonegrinderListener listener = new BonegrinderListener(context, this, chain);
        // Custom weapons are hidden too. The placeholder stores their ID so they still count for the weapon limit.
        NamespacedKey coverTag = new NamespacedKey(context.plugin(), "bonegrinder_hidden_weapon");
        customs.registerCoverTag(coverTag);
        offhandLock.countHiddenAs(coverTag, stack -> {
            Customs.WeaponInfo weapon = customs.identifyCounted(stack);
            return weapon == null ? null : weapon.id();
        });
        offhandLock.start(listener::usesBothHands, stack -> false);
        context.onDisable(chain::removeAll);
        context.onDisable(offhandLock::removeAll);
        return listener;
    }

    /** Adds the normal max enchants to copies made before it had them. */
    @Override
    protected int upgradeVersion() {
        return 1;
    }

    /** The Mimic Wand can't copy hold-to-use weapons. */
    @Override
    public boolean mimickable() {
        return false;
    }
}
