package net.rose.customplugin.weapon.skullbash;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.OffhandRouter;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.motion.Glide;
import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Skull Bash. F dashes forward: everyone the player runs into is knocked away and hurt (once per dash). Sneak + F
 * swaps the shield between the main hand and the offhand. Passive: a helmet loses 20% less durability
 * while the shield is held.
 */
public final class SkullBashListener extends AbilityListener<SkullBash> {

    private static final String DASH_ID = "skull_bash_dash";
    private static final String GLIDE_ID = "skull_bash";
    private static final long DASH_COOLDOWN_MS = 20_000;
    private static final int DASH_TICKS = 7;
    private static final double DASH_SPEED = 1.3;
    private static final double HIT_RADIUS = 1.6;
    private static final double DASH_DAMAGE = 4.0;
    private static final double KNOCKBACK = 1.1;
    private static final double KNOCKBACK_LIFT = 0.35;
    private static final double HELMET_WEAR = 0.8;

    private final OffhandRouter router;
    private final Map<UUID, BukkitTask> dashes = new HashMap<>();

    public SkullBashListener(WeaponContext context, SkullBash weapon) {
        super(context, weapon);
        this.router = context.offhand();
    }

    /**
     * F with the shield in the MAIN hand, or F with another weapon in the main hand that could not use it (then the
     * shield is in the offhand and just dashes). In the main hand, sneak + F moves the shield to the offhand instead.
     */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (!weapon.isWeapon(player.getInventory().getItemInMainHand())) {
            startDash(player);
            return;
        }
        if (sneaking) {
            swapHands(player);
            return;
        }
        startDash(player);
    }

    /**
     * F with the shield in the OFFHAND and no other custom weapon in the main hand (a weapon there takes the key
     * first, see {@link net.rose.customplugin.api.AbilityListener}). F dashes, sneak + F moves the shield back.
     */
    @EventHandler(ignoreCancelled = true)
    public void onOffhandPress(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        PlayerInventory inventory = player.getInventory();
        if (!weapon.isWeapon(inventory.getItemInOffHand())) return;
        if (weapon.isWeapon(inventory.getItemInMainHand())) return;
        if (router.isCustomWeapon(inventory.getItemInMainHand())) return;

        event.setCancelled(true);
        if (AbilityZone.contains(player)) return; // abilities are off in the spawn zone
        if (player.isSneaking()) swapHands(player);
        else startDash(player);
    }

    private void swapHands(Player player) {
        markOffhandUsed(player); // the press is spent here, so a weapon in the other hand stays out of it
        PlayerInventory inventory = player.getInventory();
        ItemStack main = inventory.getItemInMainHand();
        inventory.setItemInMainHand(inventory.getItemInOffHand());
        inventory.setItemInOffHand(main);
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 1.0f, 1.2f);
    }

    private void startDash(Player player) {
        if (onCooldown(player, DASH_ID) || dashes.containsKey(player.getUniqueId())) return;

        Vector direction = player.getLocation().getDirection().setY(0);
        if (direction.lengthSquared() < 1.0E-6) return;
        direction.normalize();

        startCooldown(player, DASH_ID, "Skull Bash", DASH_COOLDOWN_MS);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 0.7f, 1.4f);
        dash(player, direction);
    }

    private void dash(Player player, Vector direction) {
        Set<UUID> hit = new HashSet<>();
        BukkitTask task = new BukkitRunnable() {
            private int ticks = 0;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || ticks >= DASH_TICKS) {
                    stopDash(player);
                    return;
                }

                if (ticks == 0) {
                    Vector velocity = direction.clone().multiply(DASH_SPEED);
                    velocity.setY(Math.max(player.getVelocity().getY(), 0.0));
                    Glide.launch(plugin, player, GLIDE_ID, velocity);
                }
                player.setFallDistance(0);
                player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation().add(0, 0.2, 0), 3, 0.3, 0.1, 0.3, 0.02);

                for (Entity entity : player.getNearbyEntities(HIT_RADIUS, 1.3, HIT_RADIUS)) {
                    if (!Targets.canTarget(player, entity) || !hit.add(entity.getUniqueId())) continue;
                    bash(player, (LivingEntity) entity, direction);
                }
                ticks++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
        dashes.put(player.getUniqueId(), task);
    }

    private void bash(Player player, LivingEntity victim, Vector direction) {
        markDeath(victim, player);
        TrueDamage.of(DASH_DAMAGE).attacker(player).apply(victim);

        if (!Targets.isGone(victim)) {
            Vector away = victim.getLocation().toVector().subtract(player.getLocation().toVector()).setY(0);
            if (away.lengthSquared() < 1.0E-6) away = direction.clone();
            away.normalize().multiply(KNOCKBACK).setY(KNOCKBACK_LIFT);
            victim.setVelocity(away);
        }
        victim.getWorld().spawnParticle(Particle.CRIT, victim.getLocation().add(0, 1, 0), 12, 0.3, 0.4, 0.3, 0.2);
        victim.getWorld().playSound(victim.getLocation(), Sound.ITEM_MACE_SMASH_GROUND, 0.8f, 1.2f);
    }

    private void stopDash(Player player) {
        BukkitTask task = dashes.remove(player.getUniqueId());
        if (task != null) task.cancel();
        Glide.stop(plugin, player, GLIDE_ID);
    }

    /** Holding the shield in either hand makes the worn helmet lose 20% less durability (rounded at random). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onItemDamage(PlayerItemDamageEvent event) {
        ItemStack item = event.getItem();
        if (item.getType().getEquipmentSlot() != EquipmentSlot.HEAD) return;

        Player player = event.getPlayer();
        if (!weapon.isWeapon(player.getInventory().getItemInMainHand())
                && !weapon.isWeapon(player.getInventory().getItemInOffHand())) return;

        double reduced = event.getDamage() * HELMET_WEAR;
        int damage = (int) Math.floor(reduced);
        if (ThreadLocalRandom.current().nextDouble() < reduced - damage) damage++;
        event.setDamage(damage);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        stopDash(player);
    }

    @Override
    protected void onPlayerDeath(Player player) {
        stopDash(player);
    }

    public void shutdown() {
        for (BukkitTask task : dashes.values()) task.cancel();
        dashes.clear();
    }
}
