package net.rose.customplugin.weapon.darkmatterblade;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Dark Matter Blade.
 * <ul>
 *   <li>Passive: the final melee hit on a player (or a Mannequin, for testing) spawns a big dark explosion on the
 *       body that damages every player and Mannequin around it.</li>
 *   <li>Offhand (F): turn into black matter for {@value #FORM_SECONDS} seconds: invisible and shown to everyone else
 *       as the dark matter orb model (no particles), and able to fly. Works in every game mode except spectator. The form
 *       deals no damage of its own; the area damage belongs to the passive.</li>
 * </ul>
 */
public final class DarkMatterBladeListener extends AbilityListener<DarkMatterBlade> {

    private static final String FORM_ID = "black_matter";
    static final int FORM_SECONDS = 3;
    private static final int FORM_TICKS = FORM_SECONDS * 20;
    private static final long FORM_COOLDOWN_MS = 30_000;
    private static final float FORM_FLY_SPEED = 0.07f;      // Bukkit's default is 0.1
    // Fastest legitimate movement at FORM_FLY_SPEED, in blocks per client tick, with 15% leeway.
    private static final double MAX_HORIZONTAL = 0.76 * 1.15;       // sprint flying
    private static final double MAX_UP = 0.26 * 1.15;
    private static final int BURST_TICKS = 10;                      // movement that can be saved up for lag spikes
    private static final float ORB_SCALE = 3.0f;
    private static final String ORB_MODEL = "dark_matter_orb";

    private static final double EXPLOSION_RADIUS = 6.0;
    private static final double EXPLOSION_HEARTS = 4;
    private static final double EXPLOSION_DAMAGE = EXPLOSION_HEARTS * 2.0; // true damage at the centre, 0 at the edge
    private static final double EXPLOSION_PUSH = 0.9;
    private static final int EXPLOSION_GROW_TICKS = 8;

    private static final Particle.DustOptions BLACK = new Particle.DustOptions(Color.fromRGB(8, 4, 14), 2.2f);
    private static final Particle.DustTransition VOID_FADE =
            new Particle.DustTransition(Color.fromRGB(0, 0, 0), Color.fromRGB(110, 40, 190), 2.0f);

    private final Map<UUID, Form> forms = new HashMap<>();
    /** Attackers whose explosion is being dealt right now, so a kill made by the blast can't chain another one. */
    private final Set<UUID> exploding = new HashSet<>();

    private static final class Form {
        private final boolean wasAllowFlight;
        private final boolean wasFlying;
        private final float wasFlySpeed;
        private ItemDisplay orb;
        private BukkitTask task;
        /** Distance the player may still move; refills with real time, so ping and server lag don't eat into it. */
        private double horizontalLeft = MAX_HORIZONTAL * BURST_TICKS;
        private double upLeft = MAX_UP * BURST_TICKS;
        private long refilledAt = System.nanoTime();

        private Form(Player player) {
            this.wasAllowFlight = player.getAllowFlight();
            this.wasFlying = player.isFlying();
            this.wasFlySpeed = player.getFlySpeed();
        }
    }

    public DarkMatterBladeListener(WeaponContext context, DarkMatterBlade blade) {
        super(context, blade);
    }

    /**
     * MONITOR, so it only fires for a kill that really happened (a totem that saved the victim is not a death). Only a
     * plain melee hit from the blade in the main hand counts, not another weapon's ability and not the blast itself.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(EntityDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(victim instanceof Player || victim instanceof Mannequin)) return;
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim) || exploding.contains(killer.getUniqueId())) return;
        if (!wields(killer)) return;
        if (AbilityZone.blocks(killer, victim)) return;

        if (!(victim.getLastDamageCause() instanceof EntityDamageByEntityEvent hit)) return;
        if (!killer.equals(hit.getDamager())) return;
        EntityDamageEvent.DamageCause cause = hit.getCause();
        if (cause != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && cause != EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) return;

        explode(killer, victim);
    }

    private void explode(Player killer, LivingEntity victim) {
        Location center = victim.getLocation().add(0, victim.getHeight() * 0.5, 0);
        World world = center.getWorld();

        exploding.add(killer.getUniqueId());
        try {
            for (LivingEntity target : world.getNearbyLivingEntities(center, EXPLOSION_RADIUS)) {
                if (target.equals(victim) || target.equals(killer)) continue;
                if (!(target instanceof Player || target instanceof Mannequin)) continue; // players (and test dummies)
                if (!Targets.canTarget(killer, target)) continue;
                Vector offset = target.getBoundingBox().getCenter().subtract(center.toVector());
                if (offset.length() > EXPLOSION_RADIUS) continue;

                double falloff = 1.0 - offset.length() / EXPLOSION_RADIUS;
                if (falloff <= 0) continue;
                markDeath(target, killer);
                if (TrueDamage.of(EXPLOSION_DAMAGE * falloff).attacker(killer).type(DamageType.MAGIC).apply(target)) {
                    Vector push = offset.clone().setY(0);
                    push = push.lengthSquared() < 1.0e-4 ? new Vector(0, 0, 0) : push.normalize().multiply(EXPLOSION_PUSH * falloff);
                    target.setVelocity(target.getVelocity().add(push.setY(0.45)));
                }
            }
        } finally {
            exploding.remove(killer.getUniqueId());
        }

        explosionEffect(center);
    }

    /** A dark shell that swells out to the blast radius, with a boom at the start. */
    private void explosionEffect(Location center) {
        World world = center.getWorld();
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 1.6f, 0.5f);
        world.playSound(center, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.7f, 0.6f);
        world.playSound(center, Sound.ENTITY_WITHER_BREAK_BLOCK, 1.0f, 0.5f);
        world.spawnParticle(Particle.SQUID_INK, center, 60, 0.6, 0.6, 0.6, 0.25);

        new BukkitRunnable() {
            private int tick = 1;

            @Override
            public void run() {
                if (tick > EXPLOSION_GROW_TICKS) {
                    cancel();
                    return;
                }
                double radius = EXPLOSION_RADIUS * tick / EXPLOSION_GROW_TICKS;
                int points = 40 + tick * 10;
                double golden = Math.PI * (3 - Math.sqrt(5));
                for (int i = 0; i < points; i++) { // fibonacci sphere: evenly spread points on the shell
                    double y = 1 - 2.0 * (i + 0.5) / points;
                    double ring = Math.sqrt(1 - y * y);
                    double theta = golden * i;
                    double x = Math.cos(theta) * ring * radius;
                    double z = Math.sin(theta) * ring * radius;
                    Location at = center.clone().add(x, y * radius, z);
                    world.spawnParticle(Particle.DUST, at, 1, 0, 0, 0, 0, BLACK);
                    if (i % 3 == 0) world.spawnParticle(Particle.DUST_COLOR_TRANSITION, at, 1, 0, 0, 0, 0, VOID_FADE);
                    if (i % 9 == 0) world.spawnParticle(Particle.LARGE_SMOKE, at, 1, 0.1, 0.1, 0.1, 0.01);
                }
                if (tick == 1) world.spawnParticle(Particle.EXPLOSION, center, 2, 0.3, 0.3, 0.3, 0);
                tick++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (forms.containsKey(player.getUniqueId())) return;
        if (onCooldown(player, FORM_ID)) return; // the boss bar already shows the time left
        if (player.getGameMode() == GameMode.SPECTATOR) return;

        startCooldown(player, FORM_ID, "Black Matter", FORM_COOLDOWN_MS);
        startForm(player);
    }

    private void startForm(Player player) {
        Form form = new Form(player);
        forms.put(player.getUniqueId(), form);

        player.setAllowFlight(true);
        player.setFlying(true);
        player.setFlySpeed(FORM_FLY_SPEED);
        player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, FORM_TICKS + 5, 0, false, false, false));
        form.orb = spawnOrb(player);

        World world = player.getWorld();
        Location at = player.getLocation().add(0, 1, 0);
        world.playSound(at, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.5f);
        world.playSound(at, Sound.BLOCK_BEACON_ACTIVATE, 0.6f, 0.5f);

        form.task = new BukkitRunnable() {
            private int ticks = 0;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || forms.get(player.getUniqueId()) != form
                        || ticks >= FORM_TICKS || form.orb == null || !form.orb.isValid()
                        || !form.orb.getWorld().equals(player.getWorld())) {
                    endForm(player);
                    return;
                }
                ticks++;
                tickForm(player, form, ticks);
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void tickForm(Player player, Form form, int ticks) {
        // The orb is visible to everyone, the user included (third person / F5).
        Location center = player.getLocation().add(0, 0.9, 0);
        form.orb.teleport(center);

        float angle = ticks * 0.18f;
        form.orb.setTransformation(orbTransformation(angle));
        form.orb.setInterpolationDelay(0);
        form.orb.setInterpolationDuration(1);
        player.setFallDistance(0);
    }

    /** Creative flight speed is set by the client, so moving further than the form allows is rolled back. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFlightMove(PlayerMoveEvent event) {
        Form form = forms.get(event.getPlayer().getUniqueId());
        if (form == null) return;

        long now = System.nanoTime();
        double ticks = (now - form.refilledAt) / 50_000_000.0;
        form.refilledAt = now;
        form.horizontalLeft = refill(form.horizontalLeft, MAX_HORIZONTAL, ticks);
        form.upLeft = refill(form.upLeft, MAX_UP, ticks);

        double horizontal = Math.hypot(event.getTo().getX() - event.getFrom().getX(),
                event.getTo().getZ() - event.getFrom().getZ());
        double up = Math.max(0, event.getTo().getY() - event.getFrom().getY());
        if (horizontal > form.horizontalLeft || up > form.upLeft) {
            event.setCancelled(true);
            return;
        }
        form.horizontalLeft -= horizontal;
        form.upLeft -= up;
    }

    private static double refill(double left, double perTick, double ticks) {
        return Math.max(left, Math.min(perTick * BURST_TICKS, left + perTick * ticks));
    }

    /** Knockback and ability pulls get extra room, so they aren't rolled back. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPushed(PlayerVelocityEvent event) {
        Form form = forms.get(event.getPlayer().getUniqueId());
        if (form == null) return;

        Vector velocity = event.getVelocity();
        form.horizontalLeft += Math.hypot(velocity.getX(), velocity.getZ()) * 11; // total glide under flight drag
        form.upLeft += Math.max(0, velocity.getY()) * 3;
    }

    private ItemDisplay spawnOrb(Player player) {
        ItemStack stack = new ItemStack(Material.STICK);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(key(ORB_MODEL)); // customplugin:dark_matter_orb
        stack.setItemMeta(meta);

        ItemDisplay orb = player.getWorld().spawn(player.getLocation().add(0, 0.9, 0), ItemDisplay.class, display -> {
            display.setPersistent(false);
            display.setItemStack(stack);
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            display.setBillboard(Display.Billboard.FIXED);
            display.setViewRange(1.5f);
            display.setBrightness(new Display.Brightness(15, 15));
            display.setTeleportDuration(2);
            display.setTransformation(orbTransformation(0f));
        });
        return orb;
    }

    /** The model sits a little off-centre in its block, so it is nudged back to the middle and spun around its height. */
    private static Transformation orbTransformation(float angle) {
        Vector3f translation = new Vector3f(-0.03f * ORB_SCALE, 0.09f * ORB_SCALE, -0.03f * ORB_SCALE);
        return new Transformation(translation, new AxisAngle4f(angle, 0, 1, 0),
                new Vector3f(ORB_SCALE, ORB_SCALE, ORB_SCALE), new AxisAngle4f());
    }

    private void endForm(Player player) {
        Form form = forms.remove(player.getUniqueId());
        if (form == null) return;

        if (form.task != null) form.task.cancel();
        if (form.orb != null && form.orb.isValid()) form.orb.remove();

        if (player.isOnline()) {
            player.removePotionEffect(PotionEffectType.INVISIBILITY);
            player.setFlySpeed(form.wasFlySpeed);
            if (player.getGameMode() != GameMode.SPECTATOR) {
                player.setAllowFlight(form.wasAllowFlight);
                if (!form.wasAllowFlight || !form.wasFlying) player.setFlying(false);
            }
            player.setFallDistance(0);
            if (!player.isDead()) {
                World world = player.getWorld();
                Location at = player.getLocation().add(0, 1, 0);
                world.playSound(at, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.7f);
            }
        }
    }

    @Override
    protected void onWeaponDropped(Player player) {
        endForm(player);
    }

    @Override
    protected void onPlayerDeath(Player player) {
        endForm(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        endForm(player);
    }

    /** Plugin disabling: everyone is solid again and every orb is gone. */
    void shutdown() {
        for (UUID id : Set.copyOf(forms.keySet())) {
            Player player = plugin.getServer().getPlayer(id);
            if (player != null) {
                endForm(player);
                continue;
            }
            Form form = forms.remove(id);
            if (form != null) {
                if (form.task != null) form.task.cancel();
                if (form.orb != null && form.orb.isValid()) form.orb.remove();
            }
        }
        exploding.clear();
    }
}
