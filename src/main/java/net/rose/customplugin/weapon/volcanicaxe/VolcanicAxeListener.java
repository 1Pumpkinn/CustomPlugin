package net.rose.customplugin.weapon.volcanicaxe;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.api.target.Aim;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

public final class VolcanicAxeListener extends AbilityListener<VolcanicAxe> {

    private static final double ERUPTION_RANGE = 30.0;
    private static final double RAY_SIZE = 0.8;
    private static final long ERUPTION_COOLDOWN_MS = 30_000;
    private static final long SPIN_COOLDOWN_MS = 45_000;

    private static final String ERUPTION_ID = "volcanic_eruption";
    private static final String SPIN_ID = "volcanic_spin";

    private final EruptionEffect eruption;
    private final AxeSpinEffect spin;

    public VolcanicAxeListener(WeaponContext context, VolcanicAxe axe, EruptionEffect eruption, AxeSpinEffect spin) {
        super(context, axe);
        this.eruption = eruption;
        this.spin = spin;
    }

    @Override
    protected boolean hasSneakAbility() {
        return true;
    }

    /** F: eruption at the target; crouch + F: spinning axe. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (sneaking) {
            useSpin(player);
        } else {
            useEruption(player);
        }
    }

    @Override
    protected void onPlayerDeath(Player player) {
        spin.stop(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        spin.stop(player);
    }

    private void useEruption(Player player) {
        if (cooldowns.isOnCooldown(player, ERUPTION_ID)) return; // boss bar shows time left

        LivingEntity target = Aim.crosshairTarget(player, ERUPTION_RANGE, RAY_SIZE);
        if (target == null) {
            player.sendActionBar(Component.text("Look at a target to use Eruption", NamedTextColor.RED));
            return; // failed cast costs nothing
        }

        cooldowns.start(player, ERUPTION_ID, "Eruption", ERUPTION_COOLDOWN_MS);
        eruption.cast(player, EruptionEffect.groundBelow(target.getLocation()));
    }

    private void useSpin(Player player) {
        if (cooldowns.isOnCooldown(player, SPIN_ID)) return;

        cooldowns.start(player, SPIN_ID, "Spinning Axe", SPIN_COOLDOWN_MS);
        spin.start(player);
    }
}
