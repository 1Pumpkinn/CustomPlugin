package net.rose.customplugin.weapon.crimsondaggers;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Crimson Daggers.
 * <ul>
 *   <li>Passive: slow, light hits.</li>
 *   <li>Offhand (F): a barrage of slashes, see {@link FlurryEffect}.</li>
 *   <li>Visual: a second dagger is shown in the offhand, see {@link net.rose.customplugin.api.OffhandCover}.</li>
 * </ul>
 */
public final class CrimsonDaggersListener extends AbilityListener<CrimsonDaggers> {

    /**
     * Total melee damage with the player's base 1 included, before enchantments. Also read by {@link CrimsonDaggers}.
     * With Sharpness V (+3) a hit is 5.5, half of a Sharpness V netherite sword's 11.
     */
    static final double MELEE_DAMAGE = 2.5;

    private static final String FLURRY_ID = "crimson_daggers_flurry";
    private static final long FLURRY_COOLDOWN_MS = 30_000;

    private final FlurryEffect flurry;

    public CrimsonDaggersListener(WeaponContext context, CrimsonDaggers weapon, FlurryEffect flurry) {
        super(context, weapon);
        this.flurry = flurry;
    }

    /** F with the daggers in hand, sneaking or not: flurry. The swap itself is already cancelled. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (limitDisabled(player, EquipmentSlot.HAND)) return;
        flurry(player);
    }

    private void flurry(Player player) {
        if (onCooldown(player, FLURRY_ID)) return;
        if (!flurry.hasTarget(player)) return; // nobody in front, so no cooldown is spent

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

    /** Whether the player should have the second dagger in the offhand: daggers in the main hand and not disabled. */
    public boolean wantsBlade(Player player) {
        return wields(player);
    }
}
