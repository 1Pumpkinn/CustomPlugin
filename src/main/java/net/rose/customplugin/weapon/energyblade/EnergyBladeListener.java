package net.rose.customplugin.weapon.energyblade;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MainHand;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The Energy Blade.
 * <ul>
 *   <li>Passive: a fully charged hit (no spam clicking) has a {@value #ZAP_PERCENT}% chance to zap from the tip of the blade, dealing
 *       {@value #ZAP_HEARTS} heart of true damage on top of that hit.</li>
 *   <li>Offhand (F): after a short charge a light beam fires for 3 seconds, following the player's aim. Anything
 *       standing in it takes up to {@value #BEAM_HEARTS} hearts of true damage over the whole beam.</li>
 * </ul>
 */
public final class EnergyBladeListener extends AbilityListener<EnergyBlade> {

    private static final String BEAM_ID = "light_beam";
    private static final long BEAM_COOLDOWN_MS = 30_000;
    static final int BEAM_HEARTS = 3;
    private static final int CHARGE_TICKS = 20;
    private static final int BEAM_TICKS = 60;
    private static final int HIT_INTERVAL = 5;
    private static final double PULSE_DAMAGE = BEAM_HEARTS * 2.0 * HIT_INTERVAL / BEAM_TICKS;
    private static final double BEAM_RANGE = 24;
    private static final double BEAM_WIDTH = 0.75;                 // how close the beam has to pass to hit
    private static final float BEAM_THICKNESS = 0.9f;
    private static final double HELIX_RADIUS = 0.45;
    private static final double HELIX_STEP = 1.2;
    private static final double PARTICLE_START = 2.0;              // keeps the crosshair clear
    private static final float SPIN_PER_TICK = 0.45f;
    private static final double CASTING_SLOW = -0.4;

    static final int ZAP_PERCENT = 5;
    private static final double ZAP_CHANCE = ZAP_PERCENT / 100.0;
    static final int ZAP_HEARTS = 1;
    private static final double ZAP_DAMAGE = ZAP_HEARTS * 2.0;     // true damage, dealt on top of the hit
    private static final double ZAP_JITTER = 0.12;                 // how far the bolt wobbles off a straight line

    private static final Particle.DustOptions BEAM_CORE = new Particle.DustOptions(Color.fromRGB(0xE8, 0xFB, 0xFF), 0.8f);
    private static final Particle.DustOptions BEAM_EDGE = new Particle.DustOptions(Color.fromRGB(0x5C, 0xC8, 0xFF), 1.0f);

    /** Vanilla counts a swing as fully charged above this attack cooldown. */
    private static final float FULL_CHARGE = 0.9f;

    /** Attack charge of each player's latest swing, read before the hit resets it. */
    private final Map<UUID, Float> swingCharge = new HashMap<>();

    private final Map<UUID, Beam> beams = new HashMap<>();
    private final NamespacedKey slowKey;
    private final ItemStack beamItem = new ItemStack(Material.STICK);

    public EnergyBladeListener(WeaponContext context, EnergyBlade blade) {
        super(context, blade);
        this.slowKey = key("energy_blade_casting");
        beamItem.editMeta(meta -> meta.setItemModel(key("energy_beam")));
        context.onDisable(this::shutdown);
    }

    /** The charge has to be read here: by the time the damage event runs, the swing has already reset it. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPreAttack(PrePlayerAttackEntityEvent event) {
        Player player = event.getPlayer();
        swingCharge.put(player.getUniqueId(), player.getAttackCooldown());
    }

    @Override
    protected void onPlayerQuit(Player player) {
        swingCharge.remove(player.getUniqueId());
        stopBeam(player);
    }

    @Override
    protected void onPlayerDeath(Player player) {
        stopBeam(player);
    }

    @Override
    protected void onWeaponDropped(Player player) {
        stopBeam(player);
    }

    /**
     * MONITOR, so only a hit that really landed can zap. Only a plain melee hit rolls: not a sweep, and not the
     * beam's or the zap's own true damage.
     */
    @Override
    protected void onMeleeHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event) {
        Float charge = swingCharge.remove(attacker.getUniqueId());
        if (charge == null || charge < FULL_CHARGE) return;
        if (ThreadLocalRandom.current().nextDouble() >= ZAP_CHANCE) return;

        markDeath(victim, attacker);
        if (TrueDamage.of(ZAP_DAMAGE).attacker(attacker).type(DamageType.MAGIC).apply(victim)) {
            zapEffect(attacker, victim);
        }
    }

    /** A bolt that jumps from the tip of the blade to the victim, with a crackle at both ends. */
    private void zapEffect(Player attacker, LivingEntity victim) {
        World world = victim.getWorld();
        Location tip = tip(attacker);
        Location chest = victim.getLocation().add(0, victim.getHeight() * 0.6, 0);
        Vector path = chest.toVector().subtract(tip.toVector());
        double length = path.length();
        if (length < 0.01) return;
        Vector step = path.clone().multiply(1.0 / length);

        ThreadLocalRandom random = ThreadLocalRandom.current();
        int points = Math.max(3, (int) (length / 0.25));
        for (int i = 0; i <= points; i++) {
            double along = length * i / points;
            // The two ends stay put; the points between them wobble. nextDouble(-0, 0) throws, so skip it.
            boolean end = i == 0 || i == points;
            world.spawnParticle(Particle.ELECTRIC_SPARK,
                    tip.getX() + step.getX() * along + (end ? 0 : random.nextDouble(-ZAP_JITTER, ZAP_JITTER)),
                    tip.getY() + step.getY() * along + (end ? 0 : random.nextDouble(-ZAP_JITTER, ZAP_JITTER)),
                    tip.getZ() + step.getZ() * along + (end ? 0 : random.nextDouble(-ZAP_JITTER, ZAP_JITTER)),
                    1, 0, 0, 0, 0);
        }
        world.spawnParticle(Particle.ELECTRIC_SPARK, tip, 10, 0.12, 0.12, 0.12, 0.25);
        world.spawnParticle(Particle.DUST, chest, 8, 0.25, 0.3, 0.25, 0, BEAM_CORE);
        world.playSound(tip, Sound.ITEM_TRIDENT_THUNDER, 0.5f, 1.9f);
    }

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (beams.containsKey(player.getUniqueId())) return;
        if (onCooldown(player, BEAM_ID)) return; // the boss bar already shows the time left

        startCooldown(player, BEAM_ID, "Light Beam", BEAM_COOLDOWN_MS);
        player.swingMainHand();
        Beam beam = new Beam(player);
        beams.put(player.getUniqueId(), beam);
        slow(player);
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1f, 1.6f);
        beam.runTaskTimer(plugin, 0L, 1L);
    }

    private void stopBeam(Player player) {
        Beam beam = beams.get(player.getUniqueId());
        if (beam != null) beam.cancel();
    }

    private void shutdown() {
        new ArrayList<>(beams.values()).forEach(Beam::cancel);
    }

    private void slow(Player player) {
        AttributeInstance speed = player.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed == null || speed.getModifier(slowKey) != null) return;
        speed.addTransientModifier(new AttributeModifier(slowKey, CASTING_SLOW,
                AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
    }

    private void unslow(Player player) {
        AttributeInstance speed = player.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(slowKey);
    }

    private boolean stillHolding(Player player) {
        PlayerInventory inventory = player.getInventory();
        return weapon.isWeapon(inventory.getItemInMainHand()) || weapon.isWeapon(inventory.getItemInOffHand());
    }

    private final class Beam extends BukkitRunnable {

        private final Player owner;
        private ItemDisplay beam;
        private int tick;

        private Beam(Player owner) {
            this.owner = owner;
        }

        @Override
        public void run() {
            if (!owner.isOnline() || owner.isDead() || !stillHolding(owner) || AbilityZone.contains(owner)
                    || tick >= CHARGE_TICKS + BEAM_TICKS) {
                cancel();
                return;
            }
            if (tick < CHARGE_TICKS) {
                charge();
            } else {
                fire(tick - CHARGE_TICKS);
            }
            tick++;
        }

        @Override
        public synchronized void cancel() {
            super.cancel();
            if (beam != null) beam.remove();
            unslow(owner);
            beams.remove(owner.getUniqueId(), this);
        }

        private void charge() {
            World world = owner.getWorld();
            Location orb = tip(owner);
            double radius = 1.4 * (1.0 - (double) tick / CHARGE_TICKS) + 0.15;
            for (int i = 0; i < 3; i++) {
                double angle = tick * SPIN_PER_TICK + Math.PI * 2 * i / 3;
                world.spawnParticle(Particle.DUST, orb.clone().add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius),
                        1, 0, 0, 0, 0, BEAM_EDGE);
            }
            world.spawnParticle(Particle.END_ROD, orb, 1, 0.05, 0.05, 0.05, 0.01);
            if (tick % 5 == 0) {
                world.playSound(orb, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.6f + (float) tick / CHARGE_TICKS);
            }
        }

        private void fire(int beamTick) {
            World world = owner.getWorld();
            Location eye = owner.getEyeLocation();
            Vector direction = eye.getDirection().normalize();

            RayTraceResult wall = world.rayTraceBlocks(eye, direction, BEAM_RANGE, FluidCollisionMode.NEVER, true);
            double length = wall == null ? BEAM_RANGE : wall.getHitPosition().distance(eye.toVector());
            Vector end = eye.toVector().add(direction.clone().multiply(length));

            Location start = eye.clone().add(direction).add(0, -0.3, 0);
            Vector path = end.clone().subtract(start.toVector());
            double visualLength = path.length();
            if (visualLength > 0.5) {
                Vector step = path.multiply(1.0 / visualLength);
                draw(start, step, visualLength, beamTick);
                helix(world, start, step, visualLength, beamTick * SPIN_PER_TICK);
            }
            if (wall != null) {
                Location impact = wall.getHitPosition().toLocation(world);
                world.spawnParticle(Particle.ELECTRIC_SPARK, impact, 3, 0.15, 0.15, 0.15, 0.2);
            }

            if (beamTick == 0) world.playSound(start, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.6f, 1.8f);
            if (beamTick % 6 == 0) world.playSound(start, Sound.BLOCK_BEACON_AMBIENT, 1.2f, 2.0f);
            if (beamTick % HIT_INTERVAL == 0) pulse(eye, direction, length);
        }

        private void draw(Location start, Vector direction, double length, int beamTick) {
            Quaternionf rotation = new Quaternionf()
                    .rotationTo(new Vector3f(0, 0, 1), direction.toVector3f())
                    .rotateZ(beamTick * SPIN_PER_TICK);
            float thickness = (float) (BEAM_THICKNESS * (1.0 + 0.12 * Math.sin(beamTick * 1.3)));
            Transformation shape = new Transformation(new Vector3f(), rotation,
                    new Vector3f(thickness, thickness, (float) length), new Quaternionf());
            Location middle = start.clone().add(direction.clone().multiply(length / 2));
            middle.setYaw(0f);
            middle.setPitch(0f);

            if (beam == null || !beam.isValid()) {
                beam = middle.getWorld().spawn(middle, ItemDisplay.class, d -> {
                    d.setItemStack(beamItem);
                    d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                    d.setTransformation(shape);
                    d.setBrightness(new Display.Brightness(15, 15));
                    d.setTeleportDuration(1);
                    d.setInterpolationDuration(1);
                    d.setPersistent(false);
                    d.setInvulnerable(true);
                    d.addScoreboardTag(Targets.HELPER_TAG);
                });
                return;
            }
            beam.teleport(middle);
            beam.setInterpolationDelay(0);
            beam.setTransformation(shape);
        }

        private void helix(World world, Location start, Vector direction, double length, double roll) {
            Vector side = direction.clone().crossProduct(new Vector(0, 1, 0));
            if (side.lengthSquared() < 1.0E-6) side = new Vector(1, 0, 0);
            side.normalize();
            Vector up = direction.clone().crossProduct(side).normalize();
            for (double d = PARTICLE_START; d < length; d += HELIX_STEP) {
                double angle = roll + d * 0.9;
                Location point = start.clone().add(direction.clone().multiply(d))
                        .add(side.clone().multiply(Math.cos(angle) * HELIX_RADIUS))
                        .add(up.clone().multiply(Math.sin(angle) * HELIX_RADIUS));
                world.spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0, BEAM_EDGE);
            }
        }

        private void pulse(Location eye, Vector direction, double length) {
            World world = eye.getWorld();
            Vector from = eye.toVector();
            BoundingBox corridor = BoundingBox.of(from, from.clone().add(direction.clone().multiply(length)))
                    .expand(BEAM_WIDTH);
            for (Entity nearby : world.getNearbyEntities(corridor)) {
                if (!(nearby instanceof LivingEntity target) || !Targets.canTarget(owner, target)) continue;
                BoundingBox box = target.getBoundingBox().expand(BEAM_WIDTH);
                if (!box.contains(from) && box.rayTrace(from, direction, length) == null) continue;

                markDeath(target, owner);
                boolean hurt = TrueDamage.of(PULSE_DAMAGE).attacker(owner).type(DamageType.MAGIC)
                        .blockableByShield(direction).apply(target);
                if (hurt) {
                    world.spawnParticle(Particle.ELECTRIC_SPARK,
                            target.getLocation().add(0, target.getHeight() * 0.5, 0), 6, 0.25, 0.3, 0.25, 0.15);
                }
            }
        }
    }

    /**
     * About where the point of the blade is: just ahead of the eyes, a little to the side of the hand holding it and
     * a little below eye level.
     */
    private static Location tip(Player player) {
        Location eye = player.getEyeLocation();
        Vector forward = eye.getDirection().normalize();
        double yaw = Math.toRadians(eye.getYaw());
        // Minecraft: yaw 0 faces +Z, and the player's right is -X.
        Vector right = new Vector(-Math.cos(yaw), 0, -Math.sin(yaw));
        double side = player.getMainHand() == MainHand.LEFT ? -0.3 : 0.3;
        return eye.clone().add(forward.multiply(1.6)).add(right.multiply(side)).add(0, -0.25, 0);
    }
}