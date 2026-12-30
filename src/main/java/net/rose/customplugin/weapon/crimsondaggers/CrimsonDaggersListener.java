package net.rose.customplugin.weapon.crimsondaggers;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;

/** F triggers {@link FlurryEffect}. The second dagger is shown with {@link net.rose.customplugin.api.OffhandCover}. */
public final class CrimsonDaggersListener extends AbilityListener<CrimsonDaggers> {

    /** Melee damage including base 1. With Sharpness V: 5.5 (netherite sword: 11). */
    static final double MELEE_DAMAGE = 2.5;

    private static final String FLURRY_ID = "crimson_daggers_flurry";
    private static final long FLURRY_COOLDOWN_MS = 30_000;

    private final FlurryEffect flurry;

    public CrimsonDaggersListener(WeaponContext context, CrimsonDaggers weapon, FlurryEffect flurry) {
        super(context, weapon);
        this.flurry = flurry;
    }

    /** F (sneaking or not) starts the flurry. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (limitDisabled(player, EquipmentSlot.HAND)) return;
        flurry(player);
    }

    private void flurry(Player player) {
        if (onCooldown(player, FLURRY_ID)) return;
        if (!flurry.hasTarget(player)) return; // no target, no cooldown

        flurry.start(player);
        startCooldown(player, FLURRY_ID, "Flurry", FLURRY_COOLDOWN_MS);
    }

    @Override
    protected void onWeaponDropped(Player player) {
        flurry.forget(player);
    }

    @Override
    protected void onPlayerDeath(Player player) {
        flurry.forget(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        flurry.forget(player);
    }

    /** True if holding the daggers and not disabled. */
    public boolean wantsBlade(Player player) {
        return wields(player);
    }
}
