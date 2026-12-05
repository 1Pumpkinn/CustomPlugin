package net.rose.customPlugin.weapon.gravestonemace;

import net.kyori.adventure.bossbar.BossBar;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.RightClick;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.target.Targets;
import net.rose.customPlugin.spawn.AbilityZone;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Gravestone Mace: a mace hit slows the target, F summons a gravestone ({@link Gravestones}) and right-click leaps and
 * slams ({@link LeapSlam}), which roots the players it hits ({@link RootEffect}).
 */
public final class GravestoneMaceListener extends AbilityListener<GravestoneMace> {

    public static final int SLOW_TICKS = 5 * 20;
    public static final long GRAVESTONE_COOLDOWN_MS = 60_000;
    public static final long SLAM_COOLDOWN_MS = 30_000;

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
    protected void onOffhand(Player player, boolean sneaking) {
        if (!ready(player, GRAVESTONE_ID)) return;

        gravestones.summon(player);
        startCooldown(player, GRAVESTONE_ID, "Gravestone", BossBar.Color.WHITE, GRAVESTONE_COOLDOWN_MS);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (!RightClick.isUse(event) || event.getHand() != EquipmentSlot.HAND) return;
        if (!weapon.isWeapon(event.getItem())) return;

        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        if (limitDisabled(player, EquipmentSlot.HAND)) return;
        if (AbilityZone.contains(player)) return;
        if (RightClick.yieldsToBlock(event)) return;

        event.setCancelled(true);
        if (slam.isActive(player) || !ready(player, SLAM_ID)) return;

        slam.start(player);
        startCooldown(player, SLAM_ID, "Grave Slam", BossBar.Color.PURPLE, SLAM_COOLDOWN_MS);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMaceHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!Targets.isValidTarget(attacker, event.getEntity())) return;
        if (!weapon.isWeapon(attacker.getInventory().getItemInMainHand())) return;
        if (limitDisabled(attacker, EquipmentSlot.HAND)) return;

        ((LivingEntity) event.getEntity()).addPotionEffect(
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
