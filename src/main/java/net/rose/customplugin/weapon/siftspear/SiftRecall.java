package net.rose.customplugin.weapon.siftspear;

import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.feature.combat.CombatTeleportGuard;
import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import io.papermc.paper.entity.TeleportFlag;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntConsumer;

/** The anchor a player leaves behind, and what happens when they return to it. */
final class SiftRecall {

    static final int WINDOW_SECONDS = 10;
    private static final int PULSE_TICKS = 5;
    private static final double HEAL = 2.0; // 1 heart
    private static final double KNOCKBACK_RADIUS = 4.0;
    private static final double KNOCKBACK_STRENGTH = 1.2;
    private static final double KNOCKBACK_LIFT = 0.45;
    private static final Particle.DustOptions DUST = new Particle.DustOptions(Color.fromRGB(0x55FFFF), 1.4f);

    private final JavaPlugin plugin;
    private final SiftMarks marks;
    private final Map<UUID, Anchor> anchors = new HashMap<>();

    private record Anchor(Location location, BukkitTask task) {
    }

    SiftRecall(JavaPlugin plugin, SiftMarks marks) {
        this.plugin = plugin;
        this.marks = marks;
    }

    boolean isAnchored(Player player) {
        return anchors.containsKey(player.getUniqueId());
    }

    /**
     * @param countdown told the whole seconds left, once a second
     * @param expired   run if the window ends without the player returning
     */
    void anchor(Player player, IntConsumer countdown, Runnable expired) {
        Location location = player.getLocation();
        BukkitTask task = new BukkitRunnable() {
            private int ticks = 0;

            @Override
            public void run() {
                if (ticks >= WINDOW_SECONDS * 20) {
                    expired.run(); // clears the anchor, which cancels this task
                    return;
                }
                if (ticks % 20 == 0) countdown.accept(WINDOW_SECONDS - ticks / 20);
                ring(location, 0.8);
                ticks += PULSE_TICKS;
            }
        }.runTaskTimer(plugin, 0L, PULSE_TICKS);
        anchors.put(player.getUniqueId(), new Anchor(location, task));
        player.getWorld().playSound(location, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1f, 1.5f);
    }

    /** Returns the player to their anchor. False if the teleport was refused. The caller clears the anchor. */
    boolean activate(Player player) {
        Anchor anchor = anchors.get(player.getUniqueId());
        if (anchor == null) return false;
        Location target = anchor.location();
        List<LivingEntity> pulled = marks.targetsMarkedBy(player.getUniqueId()).stream()
                .filter(marked -> Targets.canTarget(player, marked))
                .toList();

        // This is an ability, not an escape command, so it works in combat.
        if (!teleport(player, target.clone())) return false;

        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) player.setHealth(Math.min(maxHealth.getValue(), player.getHealth() + HEAL));

        // Knockback first, so the marked players pulled in afterwards stay next to you.
        knockback(player, target, pulled);
        for (LivingEntity marked : pulled) {
            Location to = target.clone();
            to.setYaw(marked.getLocation().getYaw());
            to.setPitch(marked.getLocation().getPitch());
            teleport(marked, to);
        }
        marks.clearMarksBy(player.getUniqueId()); // the marks are spent once the ability is used

        ring(target, KNOCKBACK_RADIUS);
        target.getWorld().playSound(target, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1.3f);
        return true;
    }

    void clear(Player player) {
        Anchor anchor = anchors.remove(player.getUniqueId());
        if (anchor != null) anchor.task().cancel();
    }

    void shutdown() {
        anchors.values().forEach(anchor -> anchor.task().cancel());
        anchors.clear();
    }

    private static boolean teleport(LivingEntity player, Location to) {
        player.leaveVehicle();
        boolean[] moved = new boolean[1];
        // Mobs can be carrying riders (a skeleton horse, a chicken jockey): they come along instead of the teleport failing.
        CombatTeleportGuard.allow(() -> moved[0] = player instanceof Player
                ? player.teleport(to)
                : player.teleport(to, PlayerTeleportEvent.TeleportCause.PLUGIN, TeleportFlag.EntityState.RETAIN_PASSENGERS));
        if (moved[0]) player.setFallDistance(0f);
        return moved[0];
    }

    private static void knockback(Player caster, Location center, List<LivingEntity> excluded) {
        if (AbilityZone.contains(center)) return;
        for (Entity entity : center.getWorld().getNearbyEntities(center, KNOCKBACK_RADIUS, KNOCKBACK_RADIUS, KNOCKBACK_RADIUS)) {
            if (excluded.contains(entity) || !Targets.canTarget(caster, entity)) continue;
            LivingEntity victim = (LivingEntity) entity;

            Vector away = victim.getLocation().toVector().subtract(center.toVector()).setY(0);
            if (away.lengthSquared() < 0.01) away = center.getDirection().setY(0);
            if (away.lengthSquared() < 0.01) away = new Vector(1, 0, 0);
            victim.setVelocity(away.normalize().multiply(KNOCKBACK_STRENGTH).setY(KNOCKBACK_LIFT));
        }
    }

    private static void ring(Location center, double radius) {
        for (int i = 0; i < 24; i++) {
            double angle = Math.PI * 2 * i / 24;
            center.getWorld().spawnParticle(Particle.DUST,
                    center.getX() + Math.cos(angle) * radius, center.getY() + 0.1, center.getZ() + Math.sin(angle) * radius,
                    1, 0, 0, 0, 0, DUST);
        }
    }
}
