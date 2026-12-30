package net.rose.customplugin.weapon.skullbash;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.OffhandRouter;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.api.motion.Glide;
import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.Location;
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
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** F dashes, knocking back without damage. Sneak + F swaps hands. Passive: 20% less helmet wear. */
public final class SkullBashListener extends AbilityListener<SkullBash> {

    private static final String DASH_ID = "skull_bash_dash";
    private static final String GLIDE_ID = "skull_bash";
    private static final long DASH_COOLDOWN_MS = 20_000;
    private static final int DASH_TICKS = 7;
    private static final double DASH_SPEED = 1.3;
    /** Extra ticks of hit checks after the dash: with ping, the server sees the player arrive late. */
    private static final int LATE_HIT_TICKS = 5;
    /** How far a target may be from the player's hitbox on the dash path. */
    private static final double HIT_REACH = 1.2;
    private static final double HIT_HEIGHT = 1.3;
    private static final double PATH_STEP = 0.5;
    private static final double KNOCKBACK = 1.1;
    private static final double KNOCKBACK_LIFT = 0.35;
    private static final double HELMET_WEAR = 0.8;

    private final OffhandRouter router;
    private final Map<UUID, BukkitTask> dashes = new HashMap<>();

    public SkullBashListener(WeaponContext context, SkullBash weapon) {
        super(context, weapon);
        this.router = context.offhand();
    }

    /** F from the main hand, or passed on to the offhand shield. Sneak + F moves it to the offhand. */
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

    /** F with the shield in the offhand and no custom main-hand weapon. */
    @EventHandler(ignoreCancelled = true)
    public void onOffhandPress(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        PlayerInventory inventory = player.getInventory();
        if (!weapon.isWeapon(inventory.getItemInOffHand())) return;
        if (weapon.isWeapon(inventory.getItemInMainHand())) return;
        if (router.isCustomWeapon(inventory.getItemInMainHand())) return;

        event.setCancelled(true);
        if (AbilityZone.contains(player)) return; // no abilities in spawn
        if (player.isSneaking()) swapHands(player);
        else startDash(player);
    }

    private void swapHands(Player player) {
        markOffhandUsed(player); // stops the other hand's weapon using this press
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
            private Location previous = player.getLocation();

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || ticks >= DASH_TICKS + LATE_HIT_TICKS
                        || !player.getWorld().equals(previous.getWorld())) {
                    stopDash(player);
                    return;
                }

                boolean moving = ticks < DASH_TICKS;
                if (ticks == 0) {
                    Vector velocity = direction.clone().multiply(DASH_SPEED);
                    velocity.setY(Math.max(player.getVelocity().getY(), 0.0));
                    Glide.launch(plugin, player, GLIDE_ID, velocity);
                } else if (ticks == DASH_TICKS) {
                    Glide.stop(plugin, player, GLIDE_ID);
                }
                if (moving) {
                    player.setFallDistance(0);
                    player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation().add(0, 0.2, 0), 3, 0.3, 0.1, 0.3, 0.02);
                }

                Location now = player.getLocation();
                // Everything passed since the last check, and while dashing one step ahead too.
                Vector ahead = moving ? direction.clone().multiply(DASH_SPEED) : new Vector();
                sweep(player, previous.toVector(), now.toVector().add(ahead), direction, hit);
                previous = now;
                ticks++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
        dashes.put(player.getUniqueId(), task);
    }

    /** Bashes every target the player's hitbox comes close to anywhere between the two points. */
    private void sweep(Player player, Vector from, Vector to, Vector direction, Set<UUID> hit) {
        Vector here = player.getLocation().toVector();
        BoundingBox body = player.getBoundingBox().expand(HIT_REACH, HIT_HEIGHT, HIT_REACH);
        Vector path = to.clone().subtract(from);
        int steps = Math.max(1, (int) Math.ceil(path.length() / PATH_STEP));

        for (int i = 0; i <= steps; i++) {
            Vector point = from.clone().add(path.clone().multiply((double) i / steps));
            BoundingBox area = body.clone().shift(point.subtract(here));
            for (Entity entity : player.getWorld().getNearbyEntities(area)) {
                if (!(entity instanceof LivingEntity victim) || hit.contains(victim.getUniqueId())) continue;
                if (!Targets.canTarget(player, victim) || !player.hasLineOfSight(victim)) continue; // not through walls
                hit.add(victim.getUniqueId());
                bash(player, victim, direction);
            }
        }
    }

    private void bash(Player player, LivingEntity victim, Vector direction) {
        Vector away = victim.getLocation().toVector().subtract(player.getLocation().toVector()).setY(0);
        // Someone already passed is still knocked the way the dash is going, not back towards it.
        if (away.lengthSquared() < 1.0E-6 || away.dot(direction) < 0) away = direction.clone();
        away.normalize().multiply(KNOCKBACK).setY(KNOCKBACK_LIFT);
        victim.setVelocity(away);
        victim.getWorld().spawnParticle(Particle.CRIT, victim.getLocation().add(0, 1, 0), 12, 0.3, 0.4, 0.3, 0.2);
        victim.getWorld().playSound(victim.getLocation(), Sound.ITEM_MACE_SMASH_GROUND, 0.8f, 1.2f);
    }

    private void stopDash(Player player) {
        BukkitTask task = dashes.remove(player.getUniqueId());
        if (task != null) task.cancel();
        Glide.stop(plugin, player, GLIDE_ID);
    }

    /** 20% less helmet wear while held. */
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
