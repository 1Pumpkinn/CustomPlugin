package net.rose.customplugin.weapon.harpoon;

import net.rose.customplugin.api.motion.Glide;
import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.feature.spawn.AbilityZone;
import net.rose.customplugin.weapon.metalicmace.ChainEffects;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Trident;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class HarpoonListener extends AbilityListener<Harpoon> {

    private static final String HARPOON_ID = "harpoon_throw";
    private static final String NET_ID = "harpoon_net";
    private static final long HARPOON_COOLDOWN_MS = 10_000;
    private static final long NET_COOLDOWN_MS = 25_000;

    private static final double MAX_RANGE = 30.0;           // recall distance
    private static final int MAX_FLIGHT_TICKS = 100;
    private static final double LEAD_HAND_DROP = 0.65;      // lead start below eyes
    private static final double LEAD_TARGET_HEIGHT = 0.85;  // lead end above feet

    private static final double PULL_SPEED = 1.6;            // blocks per tick
    private static final double PULL_LIFT = 0.1;             // keeps target off the floor
    private static final double PULL_STOP_DISTANCE = 2.0;
    private static final int PULL_MAX_TICKS = 16;
    private static final double PULL_EXIT_SPEED = 0.25;      // speed kept after a player pull
    private static final String PULL_GLIDE_ID = "harpoon_pull";

    private final class Flight {
        private final Player thrower;
        private final Trident trident;
        private final ChainEffects.Link link;
        private BukkitTask task;

        private Flight(Player thrower, Trident trident, ChainEffects.Link link) {
            this.thrower = thrower;
            this.trident = trident;
            this.link = link;
        }

        private void stop() {
            if (task != null) task.cancel();
        }
    }

    private final ChainEffects chains;
    private final NetEffect nets;
    private final HarpoonVisual visual;
    /** Harpoons in flight by trident ID. */
    private final Map<UUID, Flight> flights = new HashMap<>();
    private final Set<BukkitRunnable> pulls = new HashSet<>();

    public HarpoonListener(WeaponContext context, Harpoon harpoon, ChainEffects chains, NetEffect nets,
                           HarpoonVisual visual) {
        super(context, harpoon);
        this.chains = chains;
        this.nets = nets;
        this.visual = visual;
    }

    /** F shoots the net. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (limitDisabled(player, EquipmentSlot.HAND)) return;
        if (onCooldown(player, NET_ID)) return;

        nets.launch(player);
        startCooldown(player, NET_ID, "Net", NET_COOLDOWN_MS);
    }

    /** A throw with the ability ready leashes; otherwise it's a normal trident. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof Trident thrown)) return;
        if (!(thrown.getShooter() instanceof Player player)) return;
        if (!weapon.isWeapon(thrown.getItemStack())) return;
        visual.attach(thrown); // every throw uses the harpoon model
        if (AbilityZone.contains(player) || onCooldown(player, HARPOON_ID)) return;
        EquipmentSlot hand = weapon.isWeapon(player.getInventory().getItemInMainHand())
                ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
        if (limitDisabled(player, hand)) return;

        startCooldown(player, HARPOON_ID, "Harpoon", HARPOON_COOLDOWN_MS);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_IRON_GOLEM_ATTACK, 1f, 0.8f);

        Flight flight = new Flight(player, thrown, chains.createLink(ChainEffects.LinkStyle.LEAD));
        flights.put(thrown.getUniqueId(), flight);

        flight.task = new BukkitRunnable() {
            private int ticks = 0;

            @Override
            public void run() {
                boolean gone = !player.isOnline() || player.isDead() || !thrown.isValid()
                        || !player.getWorld().equals(thrown.getWorld());
                if (gone) {
                    flights.remove(thrown.getUniqueId());
                    flight.link.remove();
                    cancel();
                    return;
                }
                if (ticks++ >= MAX_FLIGHT_TICKS || player.getLocation().distance(thrown.getLocation()) > MAX_RANGE) {
                    flights.remove(thrown.getUniqueId());
                    flight.link.remove();
                    cancel();
                    takeBack(player, thrown, thrown.getLocation());
                    return;
                }
                flight.link.update(handOf(player), visual.tail(thrown));
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    /** Pulls a valid target in and returns the harpoon. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof Trident thrown)) return;
        Flight flight = flights.remove(thrown.getUniqueId());
        if (flight == null) return;
        flight.stop();

        Player thrower = flight.thrower;
        Entity hit = event.getHitEntity();
        LivingEntity victim = hit instanceof LivingEntity living && Targets.canTarget(thrower, living) ? living : null;

        thrown.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        ItemStack returned = thrown.getItemStack().clone();
        Location hitAt = thrown.getLocation();

        // wait for vanilla hit handling
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            visual.detach(thrown);
            if (thrown.isValid()) thrown.remove();
            giveBack(thrower, returned, hitAt);
            if (victim != null && thrower.isOnline() && !thrower.isDead()) {
                pull(thrower, victim, flight.link);
            } else {
                flight.link.remove();
            }
        });
    }

    @Override
    protected void onPlayerQuit(Player player) {
        for (Iterator<Flight> it = flights.values().iterator(); it.hasNext(); ) {
            Flight flight = it.next();
            if (!flight.thrower.equals(player)) continue;
            flight.stop();
            flight.link.remove();
            if (flight.trident.isValid()) {
                giveBack(player, flight.trident.getItemStack().clone(), flight.trident.getLocation());
                visual.detach(flight.trident);
                flight.trident.remove();
            }
            it.remove();
        }
    }

    /** Ends all flights and pulls on disable. */
    public void shutdown() {
        for (Flight flight : new ArrayList<>(flights.values())) {
            flight.stop();
            flight.link.remove();
        }
        flights.clear();
        for (BukkitRunnable pull : new ArrayList<>(pulls)) pull.cancel();
        pulls.clear();
    }

    private static Location handOf(Player player) {
        return player.getEyeLocation().subtract(0, LEAD_HAND_DROP, 0);
    }

    /** Returns the harpoon, or drops it at {@code at} if the thrower is gone. */
    private void takeBack(Player thrower, Trident trident, Location at) {
        trident.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        ItemStack item = trident.getItemStack().clone();
        visual.detach(trident);
        trident.remove();
        giveBack(thrower, item, at);
    }

    private static void giveBack(Player thrower, ItemStack item, Location fallback) {
        if (thrower.isOnline() && thrower.getGameMode() == GameMode.CREATIVE) return; // creative throws don't use the item
        if (!thrower.isOnline() || thrower.isDead()) {
            fallback.getWorld().dropItemNaturally(fallback, item); // don't lose the item
            return;
        }
        for (ItemStack leftover : thrower.getInventory().addItem(item).values()) {
            thrower.getWorld().dropItemNaturally(thrower.getLocation(), leftover);
        }
    }

    private static boolean inCobweb(LivingEntity entity) {
        return entity.getLocation().getBlock().getType() == Material.COBWEB
                || entity.getEyeLocation().getBlock().getType() == Material.COBWEB;
    }

    private void pull(Player thrower, LivingEntity target, ChainEffects.Link link) {
        thrower.getWorld().playSound(target.getLocation(), Sound.BLOCK_ANVIL_LAND, 1f, 1.2f);
        boolean startedInWeb = inCobweb(target);

        // Player pulls are timed, as their position lags by ping.
        int travelTicks = !(target instanceof Player) ? PULL_MAX_TICKS : Math.min(PULL_MAX_TICKS, (int) Math.ceil(
                (thrower.getLocation().distance(target.getLocation()) - PULL_STOP_DISTANCE) / PULL_SPEED));

        BukkitRunnable pull = new BukkitRunnable() {
            private Vector sent; // players only
            private int ticks = 0;

            @Override
            public void run() {
                if (!thrower.isOnline() || thrower.isDead() || Targets.isGone(target)
                        || !thrower.getWorld().equals(target.getWorld())) {
                    finish();
                    return;
                }

                boolean arrived = thrower.getLocation().distance(target.getLocation()) <= PULL_STOP_DISTANCE;
                boolean caughtInWeb = !startedInWeb && inCobweb(target); // stop the pull in a new cobweb
                if (arrived || caughtInWeb || ticks >= travelTicks) {
                    finish();
                    return;
                }

                link.update(handOf(thrower), target.getLocation().add(0, LEAD_TARGET_HEIGHT, 0));

                Vector toward = thrower.getLocation().toVector().subtract(target.getLocation().toVector());
                Vector velocity = toward.normalize().multiply(PULL_SPEED);
                // only lift if the target isn't above the thrower,
                // so higher targets still come down
                boolean above = target.getLocation().getY() > thrower.getLocation().getY() + 0.5;
                if (!above) velocity.setY(Math.max(velocity.getY(), PULL_LIFT));
                if (target instanceof Player pulled) {
                    sent = Glide.steer(plugin, pulled, PULL_GLIDE_ID, sent, velocity);
                } else {
                    target.setVelocity(velocity); // mobs are server-moved, no rubber banding
                }
                ticks++;
            }

            private void finish() {
                if (sent != null && target instanceof Player pulled) {
                    Glide.stop(plugin, pulled, PULL_GLIDE_ID);
                    pulled.setVelocity(sent.clone().multiply(PULL_EXIT_SPEED));
                }
                link.remove();
                pulls.remove(this);
                cancel();
            }
        };
        pulls.add(pull);
        pull.runTaskTimer(plugin, 0L, 1L);
    }
}
