package net.rose.customplugin.weapon.peppermintcutlass;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Peppermint Cutlass.
 * <ul>
 *   <li>Offhand (F): Sugar Rush, Speed II and Regeneration II for 5 seconds on you.</li>
 * </ul>
 */
public final class PeppermintCutlassListener extends AbilityListener<PeppermintCutlass> {

    private static final String RUSH_ID = "sugar_rush";
    private static final long RUSH_COOLDOWN_MS = 25_000;
    private static final int RUSH_TICKS = 5 * 20;
    private static final int RUSH_SPEED_AMPLIFIER = 1;       // Speed II
    private static final int RUSH_REGENERATION_AMPLIFIER = 1; // Regeneration II

    public PeppermintCutlassListener(WeaponContext context, PeppermintCutlass weapon) {
        super(context, weapon);
    }

    /** F with the cutlass in hand. The swap is already cancelled by the base class. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (onCooldown(player, RUSH_ID)) return; // the boss bar already shows the time left

        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, RUSH_TICKS, RUSH_SPEED_AMPLIFIER, false, true, true));
        player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, RUSH_TICKS, RUSH_REGENERATION_AMPLIFIER, false, true, true));

        startCooldown(player, RUSH_ID, "Sugar Rush", RUSH_COOLDOWN_MS);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_BURP, 0.7f, 1.6f);
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.5f);
        player.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, player.getLocation().add(0, 1, 0), 20, 0.4, 0.6, 0.4, 0.1);
    }
}
