package net.rose.customplugin.weapon.collar;

import io.papermc.paper.event.player.PlayerTrackEntityEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.RightClick;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.feature.combat.CombatTeleportGuard;
import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Silverfish;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityUnleashEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Leash controls:
 * <ul>
 *   <li>Right-click a player or mob: collar and leash them. Right-click again to pet.</li>
 *   <li>Shift + right-click: tug them towards you.</li>
 *   <li>F: let go.</li>
 * </ul>
 *
 * <p>An invisible helper mob follows the victim to draw the lead, since players can't be leashed in vanilla.
 * The victim can't go further than {@link #LEASH_LENGTH} blocks, jingles when moving, and wears a visual-only
 * collar.
 *
 * <p>The leash ends if it's dropped, either side dies or leaves, enters spawn, or becomes untargetable.
 */
public final class CollarListener extends AbilityListener<Collar> {

    private static final String TUG_ID = "collar_tug";
    private static final long TUG_COOLDOWN_MS = 2_000;
    /** Max distance before the victim is stopped or pulled. */
    private static final double LEASH_LENGTH = 6.0;
    /** Past this (dash, pearl, launch) the victim is snapped back to the owner. */
    private static final double SNAP_LENGTH = 12.0;
    /** Extra stretch allowed before a mob is pulled. */
    private static final double SLACK = 0.25;
    /** Max pull per tick. */
    private static final double MAX_PULL = 1.0;
    /** Tug does nothing closer than this. */
    private static final double MIN_TUG_DISTANCE = 2.0;
    private static final double MAX_TUG_SPEED = 2.4;
    /** Minimum upward velocity, so a tug never pushes into the ground. */
    private static final double TUG_MIN_LIFT = 0.4;
    /** Lift used to clear a one-block step. */
    private static final double TUG_STEP_LIFT = 0.55;
    private static final long TICK_PERIOD = 1L;
    /** Minimum gap between jingles. */
    private static final long JINGLE_INTERVAL_MS = 450;
    /** Minimum gap between pets. */
    private static final long PET_INTERVAL_MS = 700;
    /** Movement needed to jingle, so head turns are silent. */
    private static final double JINGLE_MIN_STEP_SQUARED = 0.0004;

    /** One active leash. */
    private static final class Leash {
        final UUID ownerId;
        final LivingEntity target;
        final Silverfish anchor;

        Leash(UUID ownerId, LivingEntity target, Silverfish anchor) {
            this.ownerId = ownerId;
            this.target = target;
            this.anchor = anchor;
        }
    }

    private final Map<UUID, Leash> byOwner = new HashMap<>();
    private final Map<UUID, Leash> byTarget = new HashMap<>();
    private final Map<UUID, Leash> byAnchor = new HashMap<>();
    private final Map<UUID, Long> lastJingle = new HashMap<>();
    private final Set<UUID> mutedCollars = new HashSet<>();
    private final Map<UUID, Long> lastPet = new HashMap<>();
    private final BukkitTask task;
    /** Collar model shown on the victim's head. */
    private final ItemStack collarOnHead;
    private int ticks;

    /** DEBUG (temporary, remove once sliding is fixed): players viewing the readout. */
    private final Set<UUID> debugViewers = new HashSet<>();
    private final Map<UUID, Location> debugLastAt = new HashMap<>();
    private int debugLed;
    private int debugHeldVictim;
    private int debugHeldOwner;
    private int debugSnap;

    public CollarListener(WeaponContext context, Collar weapon) {
        super(context, weapon);
        this.collarOnHead = createCollarItem();
        this.task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, TICK_PERIOD, TICK_PERIOD);
    }

    /** Display-only collar item, never given to anyone. */
    private ItemStack createCollarItem() {
        ItemStack item = new ItemStack(Material.STICK);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(new NamespacedKey(plugin, Collar.COLLAR_MODEL));
        item.setItemMeta(meta);
        return item;
    }

    /** F releases the leash. With nobody leashed, F goes to the offhand weapon. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        Leash own = byOwner.get(player.getUniqueId());
        if (own == null) return;
        markOffhandUsed(player);
        release(own, true);
    }

    /** Right-click: leash, pet, or tug if sneaking. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClickEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        EquipmentSlot hand = event.getHand();
        if (!weapon.isWeapon(player.getInventory().getItem(hand))) return;

        event.setCancelled(true);
        if (limitDisabled(player, hand) || AbilityZone.contains(player)) return;

        Entity clicked = event.getRightClicked();
        Leash viaAnchor = byAnchor.get(clicked.getUniqueId());
        if (viaAnchor != null) clicked = viaAnchor.target; // clicking the helper counts as clicking the victim
        if (!(clicked instanceof LivingEntity target)) return;

        Leash own = byOwner.get(player.getUniqueId());
        if (player.isSneaking()) {
            if (own != null) tug(player, own);
        } else if (own != null && own.target.equals(target)) {
            pet(player, hand, target);
        } else {
            leash(player, target);
        }
    }

    /** Shift + right-click on air or a block tugs. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(PlayerInteractEvent event) {
        if (!RightClick.isUse(event) || !weapon.isWeapon(event.getItem())) return;
        Player player = event.getPlayer();
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            event.setUseItemInHand(Event.Result.DENY); // stops the lead tying to fences
        }
        if (!player.isSneaking() || RightClick.yieldsToBlock(event)) return;

        event.setCancelled(true);
        if (limitDisabled(player, event.getHand()) || AbilityZone.contains(player)) return;
        Leash own = byOwner.get(player.getUniqueId());
        if (own != null) tug(player, own);
    }

    /** /mutecollar: toggles the jingle until the leash ends. Returns the new muted state, or null if not leashed. */
    public Boolean toggleMute(Player victim) {
        if (!byTarget.containsKey(victim.getUniqueId())) return null;
        if (mutedCollars.remove(victim.getUniqueId())) return false;
        mutedCollars.add(victim.getUniqueId());
        return true;
    }

    /** Hearts and a purr, limited by {@link #PET_INTERVAL_MS}. */
    private void pet(Player owner, EquipmentSlot hand, LivingEntity target) {
        long now = System.currentTimeMillis();
        Long last = lastPet.get(owner.getUniqueId());
        if (last != null && now - last < PET_INTERVAL_MS) return;
        lastPet.put(owner.getUniqueId(), now);

        owner.swingHand(hand);
        Location head = target.getEyeLocation().add(0, 0.4, 0);
        World world = target.getWorld();
        world.spawnParticle(Particle.HEART, head, 3, 0.25, 0.15, 0.25, 0.0);
        world.playSound(head, Sound.ENTITY_CAT_PURR, SoundCategory.PLAYERS, 0.8f, 1.3f);
    }

    /** Two-note bell, limited by {@link #JINGLE_INTERVAL_MS}. */
    private void jingle(Player victim) {
        if (mutedCollars.contains(victim.getUniqueId())) return;
        long now = System.currentTimeMillis();
        Long last = lastJingle.get(victim.getUniqueId());
        if (last != null && now - last < JINGLE_INTERVAL_MS) return;
        lastJingle.put(victim.getUniqueId(), now);

        Location at = victim.getLocation().add(0, 1.0, 0);
        World world = victim.getWorld();
        world.playSound(at, Sound.BLOCK_NOTE_BLOCK_BELL, SoundCategory.PLAYERS, 0.5f, 1.6f);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (victim.isOnline()) {
                world.playSound(victim.getLocation().add(0, 1.0, 0), Sound.BLOCK_NOTE_BLOCK_BELL,
                        SoundCategory.PLAYERS, 0.5f, 2.0f);
            }
        }, 2L);
    }

    private void leash(Player owner, LivingEntity target) {
        if (!Targets.canTarget(owner, target)) return;
        if (!owner.getWorld().equals(target.getWorld())) return;

        release(byOwner.get(owner.getUniqueId()), false); // one leash per owner
        release(byTarget.get(target.getUniqueId()), false); // one owner per victim

        Silverfish anchor = spawnAnchor(target);
        if (anchor == null || !anchor.setLeashHolder(owner)) {
            if (anchor != null) anchor.remove();
            owner.sendActionBar(Component.text("The leash won't hold here", NamedTextColor.RED));
            return;
        }

        if (target instanceof Player victim) {
            // Hide the helper from the victim, or their client pushes off it and they slide.
            victim.hideEntity(plugin, anchor);
        }

        Leash leash = new Leash(owner.getUniqueId(), target, anchor);
        byOwner.put(owner.getUniqueId(), leash);
        byTarget.put(target.getUniqueId(), leash);
        byAnchor.put(anchor.getUniqueId(), leash);

        showCollar(leash);
        World world = target.getWorld();
        world.playSound(target.getLocation(), Sound.ITEM_LEAD_TIED, SoundCategory.PLAYERS, 1.0f, 0.9f);
        owner.sendActionBar(Component.text("Leashed " + nameOf(target), NamedTextColor.GOLD));
        if (target instanceof Player victim) {
            victim.sendMessage(Component.text("You have been leashed by " + owner.getName() + ".", NamedTextColor.RED));
        }
    }

    /** Invisible, silent, unsaved, untargetable mob that draws the lead. */
    private Silverfish spawnAnchor(LivingEntity target) {
        Silverfish anchor = target.getWorld().spawn(anchorSpot(target), Silverfish.class, mob -> {
            mob.setInvisible(true);
            mob.setSilent(true);
            mob.setInvulnerable(true);
            mob.setAI(false);
            mob.setGravity(false);
            mob.setCollidable(false);
            mob.setPersistent(false);
            mob.setRemoveWhenFarAway(false);
            mob.setCanPickupItems(false);
            mob.addScoreboardTag(Targets.HELPER_TAG);
        });
        return anchor.isValid() ? anchor : null;
    }

    private static Location anchorSpot(LivingEntity target) {
        return target.getLocation().add(0, target.getHeight() * 0.7, 0);
    }

    /** Ends a leash and removes the helper. {@code announce} plays the sound and notifies both players. */
    private void release(Leash leash, boolean announce) {
        if (leash == null) return;
        byOwner.remove(leash.ownerId, leash);
        byTarget.remove(leash.target.getUniqueId(), leash);
        byAnchor.remove(leash.anchor.getUniqueId(), leash);
        lastJingle.remove(leash.target.getUniqueId());
        mutedCollars.remove(leash.target.getUniqueId());
        Location anchorAt = leash.anchor.getLocation();
        if (leash.anchor.isValid()) leash.anchor.remove();
        sweepLeads(anchorAt);
        hideCollar(leash);
        if (!announce) return;

        if (leash.target.isValid()) {
            leash.target.getWorld().playSound(leash.target.getLocation(), Sound.ITEM_LEAD_BREAK,
                    SoundCategory.PLAYERS, 1.0f, 1.0f);
        }
        Player owner = plugin.getServer().getPlayer(leash.ownerId);
        if (owner != null) owner.sendActionBar(Component.text("Let go of " + nameOf(leash.target), NamedTextColor.GRAY));
        if (leash.target instanceof Player victim && victim.isOnline()) {
            victim.sendMessage(Component.text("You are no longer leashed.", NamedTextColor.GREEN));
        }
    }

    /** Sends a fake helmet packet so everyone nearby (including the victim) sees the collar. Real gear is untouched. */
    private void showCollar(Leash leash) {
        sendHead(leash.target, collarOnHead);
    }

    private void hideCollar(Leash leash) {
        LivingEntity target = leash.target;
        if (!target.isValid()) return;
        ItemStack real = target.getEquipment() == null ? null : target.getEquipment().getHelmet();
        sendHead(target, real == null ? new ItemStack(Material.AIR) : real);
    }

    private static void sendHead(LivingEntity target, ItemStack shown) {
        if (!target.isValid()) return;
        for (Player viewer : target.getWorld().getNearbyPlayers(target.getLocation(), 64)) {
            viewer.sendEquipmentChange(target, EquipmentSlot.HEAD, shown);
        }
    }

    private void tug(Player owner, Leash leash) {
        if (onCooldown(owner, TUG_ID)) return; // boss bar shows time left
        LivingEntity target = leash.target;
        if (Targets.isGone(target) || !owner.getWorld().equals(target.getWorld())) return;

        Vector toOwner = center(owner).toVector().subtract(center(target).toVector());
        double distance = toOwner.length();
        if (distance < MIN_TUG_DISTANCE) return; // already close enough

        if (target.isInsideVehicle()) target.leaveVehicle(); // no escaping in a boat or on a horse
        double speed = Math.min(MAX_TUG_SPEED, 0.9 + distance * 0.12);
        Vector velocity = toOwner.normalize().multiply(speed);
        double lift = Math.max(TUG_MIN_LIFT, velocity.getY() + 0.25); // lift off the ground so friction doesn't stop the pull
        if (blockAhead(target, velocity)) lift = Math.max(lift, TUG_STEP_LIFT);
        velocity.setY(lift);
        target.setVelocity(velocity);

        World world = target.getWorld();
        world.playSound(target.getLocation(), Sound.ENTITY_FISHING_BOBBER_RETRIEVE, SoundCategory.PLAYERS, 1.0f, 0.7f);
        drawLine(owner, target);
        startCooldown(owner, TUG_ID, "Leash Tug", TUG_COOLDOWN_MS);
        debugLog("tug " + nameOf(target) + " velocity " + debugXyz(velocity.toLocation(target.getWorld())));
    }

    /** Whether a solid block is right ahead in the pull direction. */
    private static boolean blockAhead(LivingEntity target, Vector velocity) {
        Vector flat = new Vector(velocity.getX(), 0, velocity.getZ());
        if (flat.lengthSquared() < 1.0E-4) return false;
        Location ahead = target.getLocation().add(flat.normalize().multiply(0.8));
        return !ahead.getBlock().isPassable();
    }

    private static void drawLine(Player owner, LivingEntity target) {
        Location from = center(owner);
        Location to = center(target);
        Vector step = to.toVector().subtract(from.toVector());
        double length = step.length();
        if (length < 0.1) return;
        step.normalize().multiply(0.6);
        Location point = from.clone();
        for (double walked = 0; walked < length; walked += 0.6) {
            owner.getWorld().spawnParticle(Particle.CRIT, point, 1, 0, 0, 0, 0);
            point.add(step);
        }
    }

    private static Location center(LivingEntity entity) {
        return entity.getLocation().add(0, entity.getHeight() / 2, 0);
    }

    private void tick() {
        boolean refresh = ++ticks % 10 == 0; // resend, since gear updates overwrite it
        for (Leash leash : new ArrayList<>(byOwner.values())) {
            Player owner = plugin.getServer().getPlayer(leash.ownerId);
            LivingEntity target = leash.target;
            if (owner == null || !owner.isOnline() || owner.isDead() || Targets.isGone(target)
                    || !leash.anchor.isValid() || !owner.getWorld().equals(target.getWorld())
                    || !Targets.canTarget(owner, target) || AbilityZone.contains(owner)) {
                release(leash, true);
                continue;
            }

            if (refresh) showCollar(leash);
            leash.anchor.teleport(anchorSpot(target)); // keep the lead on the victim
            if (!leash.anchor.isLeashed()) { // reattach a cut lead, or end the leash
                if (!leash.anchor.setLeashHolder(owner)) release(leash, true);
                continue;
            }

            Location ownerAt = owner.getLocation();
            Location targetAt = target.getLocation();
            double distance = ownerAt.distance(targetAt);
            if (distance > SNAP_LENGTH) {
                snapBack(target, ownerAt);
                debugSnap++;
                debugLog("snap " + nameOf(target) + " to owner " + debugXyz(ownerAt));
            }
            debugTick(leash, owner, distance);
        }
        debugLed = 0;
        debugHeldVictim = 0;
        debugHeldOwner = 0;
        debugSnap = 0;
    }

    /**
     * When the owner walks away, teleports the victim to the end of the leash (no velocity, so no sliding). If
     * there's no room, the owner is held back. Mobs are pulled gently instead.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onOwnerMove(PlayerMoveEvent event) {
        Leash leash = byOwner.get(event.getPlayer().getUniqueId());
        if (leash == null || Targets.isGone(leash.target)) return;
        LivingEntity target = leash.target;
        Location to = event.getTo();
        if (!to.getWorld().equals(target.getWorld())) return;

        Location targetAt = target.getLocation();
        double newDistance = to.distance(targetAt);
        if (newDistance <= LEASH_LENGTH || newDistance >= SNAP_LENGTH) return; // slack, or snapBack handles it
        if (newDistance <= event.getFrom().distance(targetAt)) return; // walking closer

        Vector toOwner = to.toVector().subtract(targetAt.toVector()).normalize();
        if (!(target instanceof Player)) {
            if (newDistance > LEASH_LENGTH + SLACK) {
                target.setVelocity(target.getVelocity().add(toOwner.multiply(Math.min(MAX_PULL, (newDistance - LEASH_LENGTH) * 0.3))));
            }
            return;
        }

        Location led = ledSpot(to, targetAt);
        if (led == null) {
            holdBack(event); // no room to lead them
            debugHeldOwner++;
            debugLog("held owner " + event.getPlayer().getName() + " at " + debugXyz(event.getFrom()));
            return;
        }
        CombatTeleportGuard.allow(() -> target.teleport(led)); // don't count this as a combat escape
        if (target instanceof Player victim) jingle(victim);
        debugLed++;
        debugLog("led " + target.getName() + " from " + debugXyz(targetAt) + " to " + debugXyz(led)
                + " (owner moved to " + debugXyz(to) + ")");
    }

    /**
     * Spot at leash length behind the owner, adjusted up or down a couple of blocks to find room. Null if
     * there is none.
     */
    private static Location ledSpot(Location ownerTo, Location targetAt) {
        double dx = ownerTo.getX() - targetAt.getX();
        double dz = ownerTo.getZ() - targetAt.getZ();
        double sideways = Math.hypot(dx, dz);
        if (sideways < 1.0E-4) return null;
        double dy = ownerTo.getY() - targetAt.getY();
        double reach = Math.sqrt(Math.max(1.0, LEASH_LENGTH * LEASH_LENGTH - dy * dy));
        double x = ownerTo.getX() - dx / sideways * reach;
        double z = ownerTo.getZ() - dz / sideways * reach;
        for (int step : new int[]{0, 1, -1, 2, -2}) {
            Location spot = new Location(targetAt.getWorld(), x, targetAt.getY() + step, z,
                    targetAt.getYaw(), targetAt.getPitch());
            if (spot.getBlock().isPassable() && spot.clone().add(0, 1, 0).getBlock().isPassable()) return spot;
        }
        return null;
    }

    /** Stops a victim from moving past the leash. They aren't pulled back. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVictimMove(PlayerMoveEvent event) {
        Leash leash = byTarget.get(event.getPlayer().getUniqueId());
        if (leash == null) return;
        Player owner = plugin.getServer().getPlayer(leash.ownerId);
        if (owner == null || !owner.isOnline() || !owner.getWorld().equals(event.getTo().getWorld())) return;
        if (stopOutward(event, owner.getLocation())) {
            debugHeldVictim++;
            debugLog("held victim " + event.getPlayer().getName() + " at " + debugXyz(event.getFrom())
                    + " (tried " + debugXyz(event.getTo()) + ")");
        }
    }

    /** Jingles when a leashed player actually moves. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVictimJingle(PlayerMoveEvent event) {
        Player victim = event.getPlayer();
        if (!byTarget.containsKey(victim.getUniqueId())) return;
        Location from = event.getFrom();
        Location to = event.getTo();
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        if (dx * dx + dz * dz < JINGLE_MIN_STEP_SQUARED) return;
        jingle(victim);
    }

    /** Cancels a move that goes further from {@code other} than the leash allows. */
    private static boolean stopOutward(PlayerMoveEvent event, Location other) {
        Location to = event.getTo();
        double newDistance = other.distance(to);
        if (newDistance <= LEASH_LENGTH || newDistance >= SNAP_LENGTH) return false; // slack, or snapBack handles it
        if (newDistance <= other.distance(event.getFrom())) return false; // moving closer is allowed

        holdBack(event);
        return true;
    }

    /** Returns the player to their last spot inside the leash. */
    private static void holdBack(PlayerMoveEvent event) {
        Location stopped = event.getFrom().clone();
        stopped.setYaw(event.getTo().getYaw());
        stopped.setPitch(event.getTo().getPitch());
        event.setTo(stopped);
    }

    /** Teleports a victim who got far past the leash back to the owner. */
    private static void snapBack(LivingEntity target, Location ownerAt) {
        Location to = ownerAt.clone();
        to.setYaw(target.getLocation().getYaw());
        to.setPitch(target.getLocation().getPitch());
        if (target instanceof Player) {
            CombatTeleportGuard.allow(() -> target.teleport(to)); // don't count this as a combat escape
        } else {
            target.teleport(to);
        }
    }

    // Stop the helper mob being abused.

    /** Nobody can unleash the helper. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClickAnchor(PlayerInteractEntityEvent event) {
        if (byAnchor.containsKey(event.getRightClicked().getUniqueId())) event.setCancelled(true);
    }

    /** Removes lead drops if the lead is cut; the tick reattaches it. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onUnleash(EntityUnleashEvent event) {
        if (byAnchor.containsKey(event.getEntity().getUniqueId())) sweepLeads(event.getEntity().getLocation());
    }

    /** Removes the dropped lead so it isn't free loot. */
    private void sweepLeads(Location at) {
        if (at.getWorld() == null || !plugin.isEnabled()) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            for (Entity nearby : at.getWorld().getNearbyEntities(at, 2, 2, 2)) {
                if (nearby instanceof Item item && item.getItemStack().getType() == Material.LEAD
                        && item.getTicksLived() < 20) {
                    item.remove();
                }
            }
        });
    }

    /** Redirects hits on the helper to the victim. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onHitAnchor(EntityDamageEvent event) {
        Leash leash = byAnchor.get(event.getEntity().getUniqueId());
        if (leash == null) return;
        event.setCancelled(true);
        if (event instanceof EntityDamageByEntityEvent byEntity && leash.target.isValid()) {
            Entity damager = byEntity.getDamager();
            if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Entity shooter) {
                damager = shooter;
            }
            if (damager instanceof Player) leash.target.damage(byEntity.getDamage(), damager);
        }
    }

    /** The helper never targets anyone. */
    @EventHandler(ignoreCancelled = true)
    public void onAnchorTarget(EntityTargetEvent event) {
        if (byAnchor.containsKey(event.getEntity().getUniqueId())) event.setCancelled(true);
    }

    /** Shows the collar to players who come into range or join. */
    @EventHandler
    public void onTrack(PlayerTrackEntityEvent event) {
        Leash leash = byTarget.get(event.getEntity().getUniqueId());
        if (leash == null) return;
        Player viewer = event.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (viewer.isOnline() && leash.target.isValid() && byTarget.get(leash.target.getUniqueId()) == leash) {
                viewer.sendEquipmentChange(leash.target, EquipmentSlot.HEAD, collarOnHead);
            }
        }, 2L);
    }

    /** DEBUG: ops toggle console logging with /leashdebug. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDebugCommand(PlayerCommandPreprocessEvent event) {
        if (!event.getMessage().trim().equalsIgnoreCase("/leashdebug")) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!player.isOp()) return;
        boolean on = debugViewers.add(player.getUniqueId());
        if (!on) debugViewers.remove(player.getUniqueId());
        player.sendMessage(Component.text("Leash debug " + (on ? "on (logging to the console)" : "off"),
                NamedTextColor.YELLOW));
    }

    /**
     * DEBUG: logs one line per leash per active tick: distance, movement, velocity, ground state, helper offset
     * and leash actions. Victim moving while owner is 0.000 and the rest is 0 means sliding.
     */
    private void debugTick(Leash leash, Player owner, double distance) {
        if (debugViewers.isEmpty()) {
            debugLastAt.clear();
            return;
        }
        LivingEntity target = leash.target;
        Vector velocity = target.getVelocity();
        double ownerStep = debugStep(owner);
        double victimStep = debugStep(target);
        boolean quiet = ownerStep == 0 && victimStep == 0 && debugLed == 0 && debugHeldVictim == 0
                && debugHeldOwner == 0 && debugSnap == 0 && Math.hypot(velocity.getX(), velocity.getZ()) < 0.001;
        if (quiet) return; // nothing happened
        double anchorOff = leash.anchor.getLocation().distance(anchorSpot(target));
        debugLog(String.format(Locale.ROOT,
                "tick %d | dist %.2f | owner %.3f | victim %.3f | vel (%.3f, %.3f, %.3f) | ground %b | anchor off %.2f"
                        + " | led %d | held victim %d | held owner %d | snap %d",
                ticks, distance, ownerStep, victimStep, velocity.getX(), velocity.getY(), velocity.getZ(),
                target.isOnGround(), anchorOff, debugLed, debugHeldVictim, debugHeldOwner, debugSnap));
    }

    private void debugLog(String message) {
        if (!debugViewers.isEmpty()) plugin.getLogger().info("[leashdebug] " + message);
    }

    private static String debugXyz(Location at) {
        return String.format(Locale.ROOT, "(%.2f, %.2f, %.2f)", at.getX(), at.getY(), at.getZ());
    }

    /** DEBUG: horizontal distance moved since last tick. */
    private double debugStep(Entity entity) {
        Location now = entity.getLocation();
        Location last = debugLastAt.put(entity.getUniqueId(), now);
        if (last == null || !last.getWorld().equals(now.getWorld())) return 0;
        return Math.hypot(now.getX() - last.getX(), now.getZ() - last.getZ());
    }

    @Override
    protected void onWeaponDropped(Player player) {
        release(byOwner.get(player.getUniqueId()), true);
    }

    @Override
    protected void onPlayerDeath(Player player) {
        release(byOwner.get(player.getUniqueId()), true);
        release(byTarget.get(player.getUniqueId()), true);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        release(byOwner.get(player.getUniqueId()), true);
        release(byTarget.get(player.getUniqueId()), true);
    }

    /** Removes all leashes and helpers on disable. */
    public void shutdown() {
        task.cancel();
        for (Leash leash : new ArrayList<>(byOwner.values())) release(leash, false);
        byOwner.clear();
        byTarget.clear();
        byAnchor.clear();
        lastJingle.clear();
        lastPet.clear();
        mutedCollars.clear();
    }

    private static String nameOf(LivingEntity entity) {
        return entity instanceof Player player ? player.getName() : entity.getName();
    }
}
