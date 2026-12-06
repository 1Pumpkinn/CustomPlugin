package net.rose.customPlugin.weapon.collar;

import io.papermc.paper.event.player.PlayerTrackEntityEvent;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.RightClick;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.target.Targets;
import net.rose.customPlugin.combat.CombatTeleportGuard;
import net.rose.customPlugin.spawn.AbilityZone;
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
 * The Leash's abilities. You hold the leash; whoever you leash wears the collar.
 *
 * <ul>
 *   <li><b>Right-click</b> a player (or mob) with the leash: they get a collar and are leashed to you. Players can't be leashed the
 *       vanilla way, so an invisible, silent, invulnerable helper mob follows the victim and is leashed to the owner:
 *       that is what draws the lead. The victim can't unleash it, can't be freed by anyone else and can't get further
 *       than {@link #LEASH_LENGTH} blocks from the owner: walking past the end of the leash just stops them in place,
 *       and an owner who walks away leads them along (they are moved, never pushed, so they don't slide). If they
 *       teleport far away they are snapped back to the owner. Right-click the leashed one again to let go.</li>
 *   <li>While leashed, the victim wears the collar on their head for everyone else (a visual only: their helmet is untouched).</li>
 *   <li><b>Shift + right-click</b> (on the victim or in the air): tug the leash, pulling the victim hard towards you.</li>
 * </ul>
 *
 * The leash ends when the owner drops the leash, dies or leaves, when the victim dies or leaves, or when either of
 * them enters the spawn zone (abilities are off there) or becomes untargetable (trust).
 */
public final class CollarListener extends AbilityListener<Collar> {

    private static final String TUG_ID = "collar_tug";
    private static final long TUG_COOLDOWN_MS = 2_000;
    /** The leash is slack up to this far; past it the victim is dragged back. */
    private static final double LEASH_LENGTH = 6.0;
    /** Past this far (a dash, a pearl, a launch) the victim is snapped back to the owner at once. */
    private static final double SNAP_LENGTH = 12.0;
    /** A leashed mob is only pulled once the leash is stretched this far past its length. */
    private static final double SLACK = 0.25;
    /** The most a stretched leash pulls a victim along each tick. */
    private static final double MAX_PULL = 1.0;
    /** A tug does nothing to someone already this close. */
    private static final double MIN_TUG_DISTANCE = 2.0;
    private static final double MAX_TUG_SPEED = 2.4;
    private static final long TICK_PERIOD = 1L;

    /** One live leash. */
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
    private final BukkitTask task;
    /** What everyone sees on a leashed head: the collar model, drawn with its "head" display transform. */
    private final ItemStack collarOnHead;
    private int ticks;

    /** DEBUG (temporary, remove with the debug methods below once the sliding is fixed): who is watching the readout. */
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

    /** The collar worn by the victim: a plain item with the collar model, it is never given to anyone. */
    private ItemStack createCollarItem() {
        ItemStack item = new ItemStack(Material.STICK);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(new NamespacedKey(plugin, Collar.COLLAR_MODEL));
        item.setItemMeta(meta);
        return item;
    }

    /** F is left alone: the leash uses right-click only. */
    @Override
    protected boolean usesOffhand() {
        return false;
    }

    // ------------------------------------------------------------------ Right-click

    /** Right-click on a player or mob with the leash: collar and leash them, let go of them, or (sneaking) tug. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClickEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        EquipmentSlot hand = event.getHand();
        if (!weapon.isWeapon(player.getInventory().getItem(hand))) return;

        event.setCancelled(true);
        if (limitDisabled(player, hand) || AbilityZone.contains(player)) return;

        Entity clicked = event.getRightClicked();
        Leash viaAnchor = byAnchor.get(clicked.getUniqueId());
        if (viaAnchor != null) clicked = viaAnchor.target; // the helper sits on its victim: clicking it is clicking them
        if (!(clicked instanceof LivingEntity target)) return;

        Leash own = byOwner.get(player.getUniqueId());
        if (player.isSneaking()) {
            if (own != null) tug(player, own);
        } else if (own != null && own.target.equals(target)) {
            release(own, true);
        } else {
            leash(player, target);
        }
    }

    /** Shift + right-click in the air (or on a block): tug the leash. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(PlayerInteractEvent event) {
        if (!RightClick.isUse(event) || !weapon.isWeapon(event.getItem())) return;
        Player player = event.getPlayer();
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            event.setUseItemInHand(Event.Result.DENY); // a lead would tie a knot on a fence and be used up
        }
        if (!player.isSneaking() || RightClick.yieldsToBlock(event)) return;

        event.setCancelled(true);
        if (limitDisabled(player, event.getHand()) || AbilityZone.contains(player)) return;
        Leash own = byOwner.get(player.getUniqueId());
        if (own != null) tug(player, own);
    }

    // ------------------------------------------------------------------ Leashing

    private void leash(Player owner, LivingEntity target) {
        if (!Targets.isValidTarget(owner, target)) return;
        if (!owner.getWorld().equals(target.getWorld())) return;

        release(byOwner.get(owner.getUniqueId()), false); // one leash per owner...
        release(byTarget.get(target.getUniqueId()), false); // ...and one owner per victim

        Silverfish anchor = spawnAnchor(target);
        if (anchor == null || !anchor.setLeashHolder(owner)) {
            if (anchor != null) anchor.remove();
            owner.sendActionBar(Component.text("The leash won't hold here", NamedTextColor.RED));
            return;
        }

        if (target instanceof Player victim) {
            // The helper sits inside the victim's hitbox. The victim's own client does not know it is not solid and
            // pushes itself away from it, which glides them along like ice. They never receive it, so nothing pushes.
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

    /** The invisible mob that draws the lead: silent, untouchable, not saved, and never a target for abilities. */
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

    /** Ends a leash and removes its anchor. {@code announce} plays the sound and tells the owner and victim. */
    private void release(Leash leash, boolean announce) {
        if (leash == null) return;
        byOwner.remove(leash.ownerId, leash);
        byTarget.remove(leash.target.getUniqueId(), leash);
        byAnchor.remove(leash.anchor.getUniqueId(), leash);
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

    // ------------------------------------------------------------------ The collar on their head

    /**
     * Shows the collar on the victim's head to everyone nearby. It is only sent as an equipment packet: the victim's
     * real helmet is never touched, so nothing can be lost, and it is put back on screen when the leash ends.
     */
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
            if (viewer.equals(target)) continue; // their own screen needs no update
            viewer.sendEquipmentChange(target, EquipmentSlot.HEAD, shown);
        }
    }

    // ------------------------------------------------------------------ Tugging

    private void tug(Player owner, Leash leash) {
        if (!ready(owner, TUG_ID)) return; // the boss bar already shows the time left
        LivingEntity target = leash.target;
        if (Targets.isGone(target) || !owner.getWorld().equals(target.getWorld())) return;

        Vector toOwner = center(owner).toVector().subtract(center(target).toVector());
        double distance = toOwner.length();
        if (distance < MIN_TUG_DISTANCE) return; // already at your feet: nothing to pull

        if (target.isInsideVehicle()) target.leaveVehicle(); // a boat or a horse is no way out
        double speed = Math.min(MAX_TUG_SPEED, 0.9 + distance * 0.12);
        Vector velocity = toOwner.normalize().multiply(speed);
        velocity.setY(velocity.getY() + 0.25); // lift them off the ground so friction doesn't eat the pull
        target.setVelocity(velocity);

        World world = target.getWorld();
        world.playSound(target.getLocation(), Sound.ENTITY_FISHING_BOBBER_RETRIEVE, SoundCategory.PLAYERS, 1.0f, 0.7f);
        drawLine(owner, target);
        startCooldown(owner, TUG_ID, "Leash Tug", BossBar.Color.RED, TUG_COOLDOWN_MS);
        debugLog("tug " + nameOf(target) + " velocity " + debugXyz(velocity.toLocation(target.getWorld())));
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

    // ------------------------------------------------------------------ Keeping the leash tight

    private void tick() {
        boolean refresh = ++ticks % 10 == 0; // equipment packets are overwritten whenever the victim's gear is resent
        for (Leash leash : new ArrayList<>(byOwner.values())) {
            Player owner = plugin.getServer().getPlayer(leash.ownerId);
            LivingEntity target = leash.target;
            if (owner == null || !owner.isOnline() || owner.isDead() || Targets.isGone(target)
                    || !leash.anchor.isValid() || !owner.getWorld().equals(target.getWorld())
                    || !Targets.isValidTarget(owner, target) || AbilityZone.contains(owner)) {
                release(leash, true);
                continue;
            }

            if (refresh) showCollar(leash);
            leash.anchor.teleport(anchorSpot(target)); // the lead is drawn to wherever the victim is
            if (!leash.anchor.isLeashed()) { // something cut it: tie it back, and give up if that fails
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
     * The owner walks away and the leash leads the leashed player along: they are moved straight to the end of the
     * leash, in place, with no push, so there is no momentum to slide on. If something solid is in the way of that
     * spot the owner is held back instead. A leashed mob is pulled along with a gentle push.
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
        if (newDistance <= LEASH_LENGTH || newDistance >= SNAP_LENGTH) return; // slack, or far enough for snapBack
        if (newDistance <= event.getFrom().distance(targetAt)) return; // walking closer

        Vector toOwner = to.toVector().subtract(targetAt.toVector()).normalize();
        if (!(target instanceof Player)) {
            if (newDistance > LEASH_LENGTH + SLACK) {
                target.setVelocity(target.getVelocity().add(toOwner.multiply(Math.min(MAX_PULL, (newDistance - LEASH_LENGTH) * 0.3))));
            }
            return;
        }

        Location led = to.clone().subtract(toOwner.multiply(LEASH_LENGTH)); // the end of the leash, towards the victim
        led.setYaw(targetAt.getYaw());
        led.setPitch(targetAt.getPitch());
        if (!led.getBlock().isPassable() || !led.clone().add(0, 1, 0).getBlock().isPassable()) {
            holdBack(event); // a wall behind them: they can't be led through it
            debugHeldOwner++;
            debugLog("held owner " + event.getPlayer().getName() + " at " + debugXyz(event.getFrom()));
            return;
        }
        CombatTeleportGuard.allow(() -> target.teleport(led)); // leading them is an ability, not an escape
        debugLed++;
        debugLog("led " + target.getName() + " from " + debugXyz(targetAt) + " to " + debugXyz(led)
                + " (owner moved to " + debugXyz(to) + ")");
    }

    /**
     * The end of the leash is a wall: a leashed player who walks (or falls, or is knocked) further from the owner than
     * the leash is long is stopped where they stand. Moving closer is always allowed. Nothing pulls them back, they
     * just stop in place.
     */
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

    /** Puts the mover back where they stood if this move takes them further than the leash allows from {@code other}. */
    private static boolean stopOutward(PlayerMoveEvent event, Location other) {
        Location to = event.getTo();
        double newDistance = other.distance(to);
        if (newDistance <= LEASH_LENGTH || newDistance >= SNAP_LENGTH) return false; // slack, or far enough for snapBack
        if (newDistance <= other.distance(event.getFrom())) return false; // moving closer is always allowed

        holdBack(event);
        return true;
    }

    /** Puts the mover back where they stood: the last spot inside the leash, always a safe place to stand. */
    private static void holdBack(PlayerMoveEvent event) {
        Location stopped = event.getFrom().clone();
        stopped.setYaw(event.getTo().getYaw());
        stopped.setPitch(event.getTo().getPitch());
        event.setTo(stopped);
    }

    /** Far past the leash (they teleported or dashed): put them back at the owner. */
    private static void snapBack(LivingEntity target, Location ownerAt) {
        Location to = ownerAt.clone();
        to.setYaw(target.getLocation().getYaw());
        to.setPitch(target.getLocation().getPitch());
        if (target instanceof Player) {
            CombatTeleportGuard.allow(() -> target.teleport(to)); // this is an ability, not an escape
        } else {
            target.teleport(to);
        }
    }

    // ------------------------------------------------------------------ The helper mob can't be used to get out

    /** Nobody can take the helper's lead off: clicking it does nothing (the collar's own click is handled above). */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClickAnchor(PlayerInteractEntityEvent event) {
        if (byAnchor.containsKey(event.getRightClicked().getUniqueId())) event.setCancelled(true);
    }

    /** If the lead is cut anyway (distance, another plugin), the tick ties it back; the lead item it drops is removed. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onUnleash(EntityUnleashEvent event) {
        if (byAnchor.containsKey(event.getEntity().getUniqueId())) sweepLeads(event.getEntity().getLocation());
    }

    /** A lead item dropped by the helper's leash breaking would be free loot: remove it a tick later. */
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

    /** Hitting the helper hits its victim instead (the helper sits inside their hitbox). */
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

    /** The helper never goes after anyone. */
    @EventHandler(ignoreCancelled = true)
    public void onAnchorTarget(EntityTargetEvent event) {
        if (byAnchor.containsKey(event.getEntity().getUniqueId())) event.setCancelled(true);
    }

    /** Someone who walks into range of a leashed player (or logs in near them) is shown the collar too. */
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

    /** DEBUG: an op types /leashdebug to turn the console log on or off (it logs while anyone has it on). */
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
     * DEBUG: while anyone has /leashdebug on, every tick that anything moved or was done, for every leash, one console line: the leash distance,
     * how far the owner and the victim each moved this tick, the victim's server velocity and whether they are on
     * the ground, how far the invisible helper mob is from where it should be, and what the leash did to them since
     * the last tick. "victim" moving while "owner" is 0.000 and everything else is 0 is the sliding.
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
        if (quiet) return; // nothing moved and nothing was done: not worth a line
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

    /** DEBUG: how far (horizontally) the entity moved since the last tick. */
    private double debugStep(Entity entity) {
        Location now = entity.getLocation();
        Location last = debugLastAt.put(entity.getUniqueId(), now);
        if (last == null || !last.getWorld().equals(now.getWorld())) return 0;
        return Math.hypot(now.getX() - last.getX(), now.getZ() - last.getZ());
    }

    // ------------------------------------------------------------------ Lifecycle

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

    /** Plugin disable: every leash ends and every helper mob is removed. */
    public void shutdown() {
        task.cancel();
        for (Leash leash : new ArrayList<>(byOwner.values())) release(leash, false);
        byOwner.clear();
        byTarget.clear();
        byAnchor.clear();
    }

    private static String nameOf(LivingEntity entity) {
        return entity instanceof Player player ? player.getName() : entity.getName();
    }
}
