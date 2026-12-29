package net.rose.customplugin.weapon.metalicmace;

import net.rose.customplugin.api.motion.Glide;
import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.api.target.Aim;
import net.rose.customplugin.api.target.Targets;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WindCharge;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

public final class MetalicMaceListener extends AbilityListener<MetalicMace> {

    private static final int PULL_RANGE = 20;               // how far away an entity can be to pull it to u
    private static final double CHAIN_HAND_DROP = 0.65;      // the chain leaves this far below the eyes (was 0.4)
    private static final double CHAIN_TARGET_HEIGHT = 0.85;  // and ends this far above the target's feet (was 1.0)
    private static final double AIM_RAY_SIZE = 0.5;         // the crosshair has to be on the target, the first one it touches is chained
    private static final double PULL_SPEED = 1.8;           // blocks per tick
    private static final double PULL_LIFT = 0.2;            // keeps the target off the floor while dragged
    private static final double PULL_STOP_DISTANCE = 2.0;
    private static final int PULL_MAX_TICKS = 12;
    private static final long PULL_COOLDOWN_MS = 20_000;

    private static final int GRAPPLE_RANGE = 35;            // how far away a block can be to grapple to it
    private static final double GRAPPLE_SPEED = 1.6;        // blocks per tick
    private static final double GRAPPLE_STOP_DISTANCE = 1.6; // from the middle of the player to the point
    private static final int GRAPPLE_MAX_TICKS = 40;
    private static final int GRAPPLE_STUCK_TICKS = 4;       // no progress for this long (blocked) ends the pull
    private static final double GRAPPLE_EXIT_SPEED = 0.3;   // fraction of the pull's speed kept when it ends

    private static final double PULL_EXIT_SPEED = 0.25;     // fraction of the pull's speed a pulled player keeps

    private static final String PULL_ID = "chain_pull";
    private static final String GRAPPLE_GLIDE_ID = "mace_grapple";
    private static final String PULL_GLIDE_ID = "mace_pull";

    private final ChainEffects chains;

    public MetalicMaceListener(WeaponContext context, MetalicMace mace, ChainEffects chains) {
        super(context, mace);
        this.chains = chains;
    }

    /**
     * Offhand key (F) while holding the Metalic Mace pulls the player or mob your crosshair is on, or, if you aren't
     * looking at one, chains you to the block you're looking at and pulls you to it. The swap itself is always cancelled.
     */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        pull(player);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getItem() == null || event.getItem().getType() != Material.WIND_CHARGE) return;
        if (!event.getAction().isRightClick()) return;
        if (!chains.isChained(event.getPlayer())) return;

        event.setCancelled(true);
        event.getPlayer().sendActionBar(Component.text("Chained - no wind charges", NamedTextColor.GRAY));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof WindCharge charge)) return;
        if (!(charge.getShooter() instanceof Player shooter)) return;
        if (chains.isChained(shooter)) event.setCancelled(true);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        chains.clear(player);
    }

    private void pull(Player player) {
        if (cooldowns.isOnCooldown(player, PULL_ID)) return; // boss bar already shows the time left

        LivingEntity target = Aim.crosshairTarget(player, PULL_RANGE, AIM_RAY_SIZE);
        if (target != null) {
            pullTarget(player, target);
            return;
        }

        RayTraceResult anchor = findAnchor(player);
        if (anchor == null) {
            player.sendActionBar(Component.text("Look at a target or a block to use Chain Pull", NamedTextColor.RED));
            return;
        }
        grapple(player, anchor);
    }

    /** The block the player is looking at (fluids and passable blocks are skipped), or null if it is out of range. */
    private RayTraceResult findAnchor(Player player) {
        RayTraceResult hit = player.getWorld().rayTraceBlocks(player.getEyeLocation(), player.getEyeLocation().getDirection(),
                GRAPPLE_RANGE, FluidCollisionMode.NEVER, true);
        return hit == null || hit.getHitBlock() == null ? null : hit;
    }

    /** Chains the player to a block and drags them to it. */
    private void grapple(Player player, RayTraceResult anchor) {
        // A touch off the surface so a floor point is above the floor and a wall point is in front of the wall.
        Vector normal = anchor.getHitBlockFace() == null ? new Vector() : anchor.getHitBlockFace().getDirection();
        Location point = anchor.getHitPosition().add(normal.multiply(0.1)).toLocation(player.getWorld());

        Location middleNow = player.getLocation().add(0, player.getHeight() * 0.5, 0);
        if (middleNow.distance(point) <= GRAPPLE_STOP_DISTANCE + 1.0) {
            player.sendActionBar(Component.text("Too close to chain to", NamedTextColor.RED)); // no cooldown spent
            return;
        }

        cooldowns.start(player, PULL_ID, "Chain Pull", PULL_COOLDOWN_MS);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_IRON_GOLEM_ATTACK, 1f, 0.8f);
        player.getWorld().playSound(point, Sound.BLOCK_ANVIL_LAND, 0.6f, 1.2f);

        ChainEffects.Link link = chains.createLink();

        // Timed rather than only measured, and patient about progress: the server sees the player a ping late.
        int travelTicks = Math.min(GRAPPLE_MAX_TICKS,
                (int) Math.ceil((middleNow.distance(point) - GRAPPLE_STOP_DISTANCE) / GRAPPLE_SPEED));
        int pingTicks = player.getPing() / 50 + 2;

        new BukkitRunnable() {
            private Vector sent;
            private int ticks = 0;
            private int stuck = 0;
            private double lastDistance = Double.MAX_VALUE;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || !player.getWorld().equals(point.getWorld())) {
                    Glide.stop(plugin, player, GRAPPLE_GLIDE_ID);
                    link.remove();
                    cancel();
                    return;
                }

                Location middle = player.getLocation().add(0, player.getHeight() * 0.5, 0);
                double distance = middle.distance(point);

                stuck = ticks <= pingTicks || distance < lastDistance - 0.05 ? 0 : stuck + 1;
                lastDistance = distance;

                if (distance <= GRAPPLE_STOP_DISTANCE || stuck >= GRAPPLE_STUCK_TICKS || ticks >= travelTicks) {
                    Glide.stop(plugin, player, GRAPPLE_GLIDE_ID);
                    if (sent != null) player.setVelocity(sent.clone().multiply(GRAPPLE_EXIT_SPEED));
                    link.remove();
                    cancel();
                    return;
                }

                Location hand = player.getEyeLocation().subtract(0, CHAIN_HAND_DROP, 0);
                link.update(hand, point);

                Vector toward = point.toVector().subtract(middle.toVector()).normalize();
                sent = Glide.steer(plugin, player, GRAPPLE_GLIDE_ID, sent, toward.multiply(GRAPPLE_SPEED));
                player.setFallDistance(0f); // the pull itself never causes fall damage
                ticks++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private static boolean inCobweb(LivingEntity entity) {
        return entity.getLocation().getBlock().getType() == Material.COBWEB
                || entity.getEyeLocation().getBlock().getType() == Material.COBWEB;
    }

    private void pullTarget(Player player, LivingEntity target) {
        cooldowns.start(player, PULL_ID, "Chain Pull", PULL_COOLDOWN_MS);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_IRON_GOLEM_ATTACK, 1f, 0.8f);

        ChainEffects.Link link = chains.createLink();
        boolean startedInWeb = inCobweb(target);

        // A pulled player flies on their own, so their pull is timed: the server sees them arrive a ping late.
        int travelTicks = !(target instanceof Player) ? PULL_MAX_TICKS : Math.min(PULL_MAX_TICKS, (int) Math.ceil(
                (player.getLocation().distance(target.getLocation()) - PULL_STOP_DISTANCE) / PULL_SPEED));

        new BukkitRunnable() {
            private Vector sent; // only for a pulled player
            private int ticks = 0;

            private void release() {
                if (sent != null && target instanceof Player pulled) {
                    Glide.stop(plugin, pulled, PULL_GLIDE_ID);
                    pulled.setVelocity(sent.clone().multiply(PULL_EXIT_SPEED));
                }
            }

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || Targets.isGone(target)
                        || !player.getWorld().equals(target.getWorld())) {
                    release();
                    link.remove();
                    cancel();
                    return;
                }

                boolean arrived = player.getLocation().distance(target.getLocation()) <= PULL_STOP_DISTANCE;
                boolean caughtInWeb = !startedInWeb && inCobweb(target); // the pull stops where the web is and they stay in it
                if (arrived || caughtInWeb || ticks >= travelTicks) {
                    release();
                    link.remove();
                    chains.bind(player, target);
                    cancel();
                    return;
                }

                Location hand = player.getEyeLocation().subtract(0, CHAIN_HAND_DROP, 0);
                Location chest = target.getLocation().add(0, CHAIN_TARGET_HEIGHT, 0);
                link.update(hand, chest);

                Vector toward = player.getLocation().toVector().subtract(target.getLocation().toVector());
                Vector velocity = toward.normalize().multiply(PULL_SPEED);
                // Lift off the floor only when the target is level with or below you; a target above you
                // keeps the downward part of the pull so it actually comes down to you.
                boolean above = target.getLocation().getY() > player.getLocation().getY() + 0.5;
                if (!above) velocity.setY(Math.max(velocity.getY(), PULL_LIFT));
                if (target instanceof Player pulled) {
                    sent = Glide.steer(plugin, pulled, PULL_GLIDE_ID, sent, velocity);
                } else {
                    target.setVelocity(velocity); // mobs are moved by the server, nothing to rubber band
                }
                ticks++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }
}
