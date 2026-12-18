package net.rose.customPlugin.weapon.santachestplate;

import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

/**
 * The giant snow storm of the Santa Chestplate. It bursts out from where the wearer was saved, grows to
 * {@link SantaChestplate#STORM_RADIUS} blocks, swirls there for {@link SantaChestplate#STORM_SECONDS} seconds and
 * deals true damage to everyone inside it once a second.
 */
final class SnowStorm extends BukkitRunnable {

    private static final int PERIOD = 2;
    private static final int GROW_TICKS = 16;
    private static final int DAMAGE_PERIOD = 20;
    private static final int FADE_TICKS = 30;
    private static final double HEIGHT = 5.0;
    private static final int ARMS = 8;
    private static final int LAYERS = 6;

    private final Player owner;
    private final DeathMessages deaths;
    private final String deathKey;
    private final Location center;
    private int age;

    SnowStorm(Player owner, DeathMessages deaths, String deathKey) {
        this.owner = owner;
        this.deaths = deaths;
        this.deathKey = deathKey;
        this.center = owner.getLocation();
    }

    @Override
    public void run() {
        if (age >= SantaChestplate.STORM_SECONDS * 20 || !owner.isOnline() || owner.getWorld() != center.getWorld()) {
            cancel();
            return;
        }
        double radius = SantaChestplate.STORM_RADIUS * Math.min(1.0, (age + PERIOD) / (double) GROW_TICKS);
        draw(radius);
        if (age % DAMAGE_PERIOD == 0 && age > 0) damage(radius);
        age += PERIOD;
    }

    private void draw(double radius) {
        World world = center.getWorld();
        for (int layer = 0; layer < LAYERS; layer++) {
            double y = HEIGHT * layer / LAYERS + 0.2;
            double reach = radius * (0.55 + 0.45 * layer / (LAYERS - 1));
            for (int arm = 0; arm < ARMS; arm++) {
                double angle = Math.PI * 2 * arm / ARMS + age * 0.2 + layer * 0.5;
                Location point = center.clone().add(Math.cos(angle) * reach, y, Math.sin(angle) * reach);
                world.spawnParticle(Particle.SNOWFLAKE, point, 3, 0.3, 0.3, 0.3, 0.02, null, true);
            }
        }
        world.spawnParticle(Particle.ITEM_SNOWBALL, center.clone().add(0, 1.5, 0), 25,
                radius * 0.5, 1.2, radius * 0.5, 0.1, null, true);
        world.spawnParticle(Particle.CLOUD, center.clone().add(0, HEIGHT, 0), 12,
                radius * 0.5, 0.2, radius * 0.5, 0.02, null, true);
        if (age % 10 == 0) {
            float fade = Math.min(1f, (SantaChestplate.STORM_SECONDS * 20 - age) / (float) FADE_TICKS);
            world.playSound(center, Sound.ENTITY_BREEZE_WHIRL, SoundCategory.PLAYERS, fade, 0.8f);
            world.playSound(center, Sound.BLOCK_POWDER_SNOW_BREAK, SoundCategory.PLAYERS, fade, 0.6f);
        }
    }

    private void damage(double radius) {
        for (LivingEntity victim : center.getWorld().getNearbyLivingEntities(center, radius, HEIGHT)) {
            if (!Targets.canTarget(owner, victim)) continue;
            double dx = victim.getX() - center.getX();
            double dz = victim.getZ() - center.getZ();
            if (dx * dx + dz * dz > radius * radius) continue;
            deaths.mark(victim, owner, deathKey);
            TrueDamage.of(SantaChestplate.STORM_DAMAGE).attacker(owner).type(DamageType.FREEZE).apply(victim);
            victim.setFreezeTicks(Math.min(victim.getMaxFreezeTicks(), victim.getFreezeTicks() + 60));
        }
    }
}
