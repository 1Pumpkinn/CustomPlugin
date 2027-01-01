package net.rose.customplugin.weapon.gravestonemace;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.motion.Headroom;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Hits slow. F throws a gravestone ({@link Gravestones}); sneak + F leap slams ({@link LeapSlam}) and roots
 * ({@link RootEffect}).
 */
public final class GravestoneMaceListener extends AbilityListener<GravestoneMace> {

    public static final int SLOW_TICKS = 5 * 20;
    public static final long GRAVESTONE_COOLDOWN_MS = 60_000;
    public static final long SLAM_COOLDOWN_MS = 30_000;
    /** Open blocks needed above the head to slam. */
    public static final int SLAM_HEADROOM = 5;

    private static final int SLOW_AMPLIFIER = 0;
    private static final String GRAVESTONE_ID = "gravestone";
    private static final String SLAM_ID = "gravestone_slam";

    private final Gravestones gravestones;
    private final LeapSlam slam;
    private final RootEffect roots;

    public GravestoneMaceListener(WeaponContext context, GravestoneMace mace, Gravestones gravestones, LeapSlam slam,
                                  RootEffect roots) {
        super(context, mace);
        this.gravestones = gravestones;
        this.slam = slam;
        this.roots = roots;
    }

    @Override
    protected boolean hasSneakAbility() {
        return true;
    }

    /** F throws; sneak + F slams. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (sneaking) {
            if (limitDisabled(player, EquipmentSlot.HAND)) return; // same check as right-click
            if (slam.isActive(player) || onCooldown(player, SLAM_ID)) return;
            if (!Headroom.require(player, SLAM_HEADROOM)) return; // keeps the cooldown

            slam.start(player);
            startCooldown(player, SLAM_ID, "Grave Slam", SLAM_COOLDOWN_MS);
            return;
        }
        if (onCooldown(player, GRAVESTONE_ID)) return;

        gravestones.throwStone(player);
        startCooldown(player, GRAVESTONE_ID, "Gravestone", GRAVESTONE_COOLDOWN_MS);
    }

    /** Slam damage slows too. */
    @Override
    protected boolean abilityDamageCounts() {
        return true;
    }

    @Override
    protected void onMeleeHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event) {
        victim.addPotionEffect(
                new PotionEffect(PotionEffectType.SLOWNESS, SLOW_TICKS, SLOW_AMPLIFIER, false, true, true));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (!roots.isRooted(player)) return;

        Location from = event.getFrom();
        Location to = event.getTo();
        boolean moved = to.getX() != from.getX() || to.getZ() != from.getZ() || to.getY() > from.getY();
        if (!moved) return;

        Location locked = to.clone();
        locked.setX(from.getX());
        locked.setZ(from.getZ());
        if (to.getY() > from.getY()) locked.setY(from.getY());
        event.setTo(locked);
    }

    @Override
    protected void onPlayerDeath(Player player) {
        slam.cancel(player);
        roots.clear(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        slam.cancel(player);
        roots.clear(player);
    }
}
