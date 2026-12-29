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

    private static final double MAX_RANGE = 30.0;           // a harpoon that flies this far from the thrower is recalled
    private static final int MAX_FLIGHT_TICKS = 100;
    private static final double LEAD_HAND_DROP = 0.65;      // the lead leaves this far below the eyes
    private static final double LEAD_TARGET_HEIGHT = 0.85;  // and ends this far above the target's feet

    private static final double PULL_SPEED = 1.6;            // blocks per tick
    private static final double PULL_LIFT = 0.1;             // keeps the target off the floor while dragged
    private static final double PULL_STOP_DISTANCE = 2.0;
    private static final int PULL_MAX_TICKS = 16;
    private static final double PULL_EXIT_SPEED = 0.25;      // fraction of the pull's speed a pulled player keeps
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
    /** Harpoons in the air: trident entity id -> its flight. Each entry is removed when the harpoon hits or is recalled. */
    private final Map<UUID, Flight> flights = new HashMap<>();
    private final Set<BukkitRunnable> pulls = new HashSet<>();

    public HarpoonListener(WeaponContext context, Harpoon harpoon, ChainEffects chains, NetEffect nets,
                           HarpoonVisual visual) {
        super(context, harpoon);
        this.chains = chains;
        this.nets = nets;
        this.visual = visual;
    }

    /** Offhand key (F) while holding the Harpoon shoots the net. The swap itself is always cancelled. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (limitDisabled(player, EquipmentSlot.HAND)) return;
        if (onCooldown(player, NET_ID)) return;

        nets.launch(player);
        startCooldown(player, NET_ID, "Net", NET_COOLDOWN_MS);
    }

    /** A Harpoon thrown while the ability is ready becomes the leashing harpoon; on cooldown it is a plain trident throw. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof Trident thrown)) return;
        if (!(thrown.getShooter() instanceof Player player)) return;
        if (!weapon.isWeapon(thrown.getItemStack())) return;
        visual.attach(thrown); // every Harpoon throw is drawn with the harpoon model, ability or not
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

    /** The harpoon hit something: a valid target is dragged to the thrower, and the harpoon goes back to them either way. */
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

        // One tick later, after vanilla has finished handling the hit.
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

    /** Ends every harpoon in the air and every pull in progress; call from the weapon's onDisable. */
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

    /** Takes a harpoon out of the world and hands it back to the thrower (dropped at {@code at} if they are gone). */
    private void takeBack(Player thrower, Trident trident, Location at) {
        trident.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        ItemStack item = trident.getItemStack().clone();
        visual.detach(trident);
        trident.remove();
        giveBack(thrower, item, at);
    }

    private static void giveBack(Player thrower, ItemStack item, Location fallback) {
        if (thrower.isOnline() && thrower.getGameMode() == GameMode.CREATIVE) return; // creative throws never used the item up
        if (!thrower.isOnline() || thrower.isDead()) {
            fallback.getWorld().dropItemNaturally(fallback, item); // the harpoon must not vanish with them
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

        // A pulled player flies on their own, so their pull is timed: the server sees them arrive a ping late.
        int travelTicks = !(target instanceof Player) ? PULL_MAX_TICKS : Math.min(PULL_MAX_TICKS, (int) Math.ceil(
                (thrower.getLocation().distance(target.getLocation()) - PULL_STOP_DISTANCE) / PULL_SPEED));

        BukkitRunnable pull = new BukkitRunnable() {
            private Vector sent; // only for a pulled player
            private int ticks = 0;

            @Override
            public void run() {
                if (!thrower.isOnline() || thrower.isDead() || Targets.isGone(target)
                        || !thrower.getWorld().equals(target.getWorld())) {
                    finish();
                    return;
                }

                boolean arrived = thrower.getLocation().distance(target.getLocation()) <= PULL_STOP_DISTANCE;
                boolean caughtInWeb = !startedInWeb && inCobweb(target); // the pull stops where the web is and they stay in it
                if (arrived || caughtInWeb || ticks >= travelTicks) {
                    finish();
                    return;
                }

                link.update(handOf(thrower), target.getLocation().add(0, LEAD_TARGET_HEIGHT, 0));

                Vector toward = thrower.getLocation().toVector().subtract(target.getLocation().toVector());
                Vector velocity = toward.normalize().multiply(PULL_SPEED);
                // Lift off the floor only when the target is level with or below the thrower; a target above them
                // keeps the downward part of the pull so it actually comes down.
                boolean above = target.getLocation().getY() > thrower.getLocation().getY() + 0.5;
                if (!above) velocity.setY(Math.max(velocity.getY(), PULL_LIFT));
                if (target instanceof Player pulled) {
                    sent = Glide.steer(plugin, pulled, PULL_GLIDE_ID, sent, velocity);
                } else {
                    target.setVelocity(velocity); // mobs are moved by the server, nothing to rubber band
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
