package net.rose.customPlugin.weapon.crimsondaggers;

import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.PrimedAbility;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Crimson Daggers.
 * <ul>
 *   <li>Passive: slow, light hits.</li>
 *   <li>Offhand (F): readies a bleed that the next hit applies, see {@link BleedEffect}.</li>
 *   <li>Sneak + offhand: a barrage of slashes, see {@link FlurryEffect}.</li>
 *   <li>Visual: a second dagger is shown in the offhand, see {@link net.rose.customPlugin.api.OffhandCover}.</li>
 * </ul>
 */
public final class CrimsonDaggersListener extends AbilityListener<CrimsonDaggers> {

    /**
     * Total melee damage with the player's base 1 included, before enchantments. Also read by {@link CrimsonDaggers}.
     * With Sharpness V (+3) a hit is 5.5, half of a Sharpness V netherite sword's 11.
     */
    static final double MELEE_DAMAGE = 2.5;

    private static final String BLEED_ID = "crimson_daggers_bleed";
    private static final long BLEED_COOLDOWN_MS = 15_000;

    private static final String FLURRY_ID = "crimson_daggers_flurry";
    private static final long FLURRY_COOLDOWN_MS = 30_000;

    private final BleedEffect bleed;
    private final FlurryEffect flurry;
    private final PrimedAbility lacerate;

    public CrimsonDaggersListener(WeaponContext context, CrimsonDaggers weapon, BleedEffect bleed, FlurryEffect flurry) {
        super(context, weapon);
        this.bleed = bleed;
        this.flurry = flurry;
        this.lacerate = primedAbility(BLEED_ID, "Lacerate", BLEED_COOLDOWN_MS);
    }

    /** F with the daggers in hand: ready the bleed. Sneaking: flurry. The swap itself is already cancelled. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (limitDisabled(player, EquipmentSlot.HAND)) return;
        if (sneaking) {
            flurry(player);
        } else if (lacerate.prime(player)) {
            player.playSound(player.getLocation(), Sound.ITEM_TRIDENT_RETURN, 0.8f, 1.6f);
        }
    }

    private void flurry(Player player) {
        if (onCooldown(player, FLURRY_ID)) return;
        if (!flurry.hasTarget(player)) return; // nobody in front, so no cooldown is spent

        flurry.start(player);
        startCooldown(player, FLURRY_ID, "Flurry", FLURRY_COOLDOWN_MS);
    }

    /**
     * A readied bleed is spent by the next melee hit that lands. MONITOR, so cancelled hits don't count. Ability damage
     * (the flurry) is true damage that shows up as a melee hit too, so it is skipped.
     */
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!lacerate.isPrimed(attacker)) return;
        if (TrueDamage.isTrueDamage(event.getEntity())) return;
        if (!weapon.isWeapon(attacker.getInventory().getItemInMainHand())) return;
        if (limitDisabled(attacker, EquipmentSlot.HAND)) return;
        if (!Targets.canTarget(attacker, event.getEntity())) return;
        // A hit stopped by a shield doesn't cut anyone: the bleed stays ready.
        if (event.isApplicable(EntityDamageEvent.DamageModifier.BLOCKING)
                && event.getDamage(EntityDamageEvent.DamageModifier.BLOCKING) < 0) return;

        lacerate.spend(attacker);
        bleed.start(attacker, (LivingEntity) event.getEntity());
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
        bleed.forget(player);
    }

    /** Whether the player should have the second dagger in the offhand: daggers in the main hand and not disabled. */
    public boolean wantsBlade(Player player) {
        return weapon.isWeapon(player.getInventory().getItemInMainHand())
                && !limitDisabled(player, EquipmentSlot.HAND);
    }
}
