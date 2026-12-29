package net.rose.customplugin.weapon.zeusdisc;

import net.rose.customplugin.api.weapon.HeldWeapon;
import net.rose.customplugin.api.PrimedAbility;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.weapon.disc.ThrownDiscListener;
import net.rose.customplugin.weapon.disc.ZeusDiscFlight;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.function.Consumer;

public final class ZeusDiscListener extends ThrownDiscListener<ZeusDisc> {

    private static final long STRIKE_COOLDOWN_MS = 20_000;

    private final ZeusLightning lightning;
    private final PrimedAbility strike;

    public ZeusDiscListener(WeaponContext context, ZeusDisc disc, ZeusLightning lightning) {
        super(context, disc);
        this.lightning = lightning;
        this.strike = primedAbility("zeus_strike", "Zeus Strike", STRIKE_COOLDOWN_MS);
    }

    /** Offhand key (F) while holding the Zeus Disc primes the next throw. The swap itself is always cancelled. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (strike.prime(player)) {
            player.playSound(player.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.5f, 1.8f);
        }
    }

    @Override
    protected PrimedAbility throwAbility() {
        return strike;
    }

    @Override
    protected ZeusDiscFlight launch(Player player, HeldWeapon held, boolean primed, Consumer<ZeusDiscFlight> onEnd) {
        return ZeusDiscFlight.launch(plugin, lightning, deaths, onEnd,
                player, held.item(), held.slot(), primed, weapon.key().getKey(), false, 1.0, null);
    }
}
