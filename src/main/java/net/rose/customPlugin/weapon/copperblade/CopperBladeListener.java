package net.rose.customPlugin.weapon.copperblade;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.List;

/**
 * Passive: melee hits are counted on the blade itself, and every {@value Oxidation#HITS_PER_STAGE} of them oxidize it
 * one stage. Offhand (F): every player nearby is struck by lightning, plus the stage's debuffs, and the blade goes
 * back to plain copper.
 */
public final class CopperBladeListener extends AbilityListener<CopperBlade> {

    private static final String ABILITY_ID = "copper_discharge";
    private static final long COOLDOWN_MS = 30_000;
    private static final double RADIUS = 8.0;
    private static final double LIGHTNING_DAMAGE = 4.0; // true damage, 2 hearts (as the Zeus Disc's strike)

    private final DeathMessages deaths;
    private final NamespacedKey hitsKey;

    public CopperBladeListener(WeaponContext context, CopperBlade blade) {
        super(context, blade);
        this.deaths = context.deaths();
        this.hitsKey = key("copper_blade_hits");
    }

    // ---------------------------------------------------------------- Passive

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof LivingEntity victim)) return;
        if (TrueDamage.isTrueDamage(victim)) return;

        ItemStack blade = attacker.getInventory().getItemInMainHand();
        if (!weapon.isWeapon(blade)) return;
        if (limitDisabled(attacker, EquipmentSlot.HAND)) return;
        if (!Targets.isValidTarget(attacker, victim)) return;

        int hits = hits(blade);
        if (hits >= Oxidation.MAX_HITS) return; // fully oxidized

        hits++;
        setHits(blade, hits);
        Oxidation stage = Oxidation.of(hits);

        if (hits % Oxidation.HITS_PER_STAGE == 0) {
            Location chest = attacker.getLocation().add(0, 1.0, 0);
            attacker.getWorld().playSound(chest, Sound.ITEM_AXE_SCRAPE, 1.0f, 0.7f);
            attacker.getWorld().spawnParticle(Particle.SCRAPE, chest, 20, 0.4, 0.6, 0.4, 0);
            attacker.sendActionBar(Component.text("Copper Blade is now " + stage.label, CopperBlade.COLOR));
        } else {
            attacker.sendActionBar(Component.text(stage.label + " ", CopperBlade.COLOR)
                    .append(Component.text(hits % Oxidation.HITS_PER_STAGE + "/" + Oxidation.HITS_PER_STAGE,
                            NamedTextColor.GRAY)));
        }
    }

    // ---------------------------------------------------------------- Ability

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (!ready(player, ABILITY_ID)) return; // the boss bar already shows the time left

        // The blade is in the main hand, or in the offhand when the main-hand weapon passed the key on.
        ItemStack blade = player.getInventory().getItemInMainHand();
        if (!weapon.isWeapon(blade)) blade = player.getInventory().getItemInOffHand();
        if (!weapon.isWeapon(blade)) return;

        // Players and mannequins (test dummies); the rest of the abilities treat mobs as targets too, but this one
        // has always been a player-only discharge.
        List<LivingEntity> targets = player.getWorld().getNearbyLivingEntities(player.getLocation(), RADIUS).stream()
                .filter(target -> target instanceof Player || target instanceof Mannequin)
                .filter(target -> Targets.isValidTarget(player, target))
                .filter(target -> target.getLocation().distanceSquared(player.getLocation()) <= RADIUS * RADIUS)
                .toList();
        if (targets.isEmpty()) {
            // Nothing is spent: no cooldown, and the oxidation stays.
            player.sendActionBar(Component.text("No players nearby", NamedTextColor.GRAY));
            return;
        }

        Oxidation stage = Oxidation.of(hits(blade));
        // Reset before any damage is dealt, so the blade is already clean if a strike has side effects.
        setHits(blade, 0);
        startCooldown(player, ABILITY_ID, "Discharge", BossBar.Color.YELLOW, COOLDOWN_MS);

        for (LivingEntity target : targets) strike(player, target, stage);

        if (stage.speedSeconds > 0) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, stage.speedSeconds * 20, 1));
        }
    }

    private void strike(Player owner, LivingEntity target, Oxidation stage) {
        if (stage.slownessSeconds > 0) {
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, stage.slownessSeconds * 20, 0));
        }
        if (stage.poisonSeconds > 0) {
            target.addPotionEffect(new PotionEffect(PotionEffectType.POISON, stage.poisonSeconds * 20, 0));
        }
        // The bolt is visual only (no fire); the damage is dealt here so the kill is credited to the owner.
        target.getWorld().strikeLightningEffect(target.getLocation());
        deaths.mark(target, owner, weapon.key().getKey());
        TrueDamage.of(LIGHTNING_DAMAGE).attacker(owner).type(DamageType.LIGHTNING_BOLT).apply(target);
    }

    // ---------------------------------------------------------------- State on the item

    private int hits(ItemStack blade) {
        return blade.getItemMeta().getPersistentDataContainer().getOrDefault(hitsKey, PersistentDataType.INTEGER, 0);
    }

    /** Stores the hit count and shows the matching texture. */
    private void setHits(ItemStack blade, int hits) {
        ItemMeta meta = blade.getItemMeta();
        meta.getPersistentDataContainer().set(hitsKey, PersistentDataType.INTEGER, hits);
        CustomModelDataComponent model = meta.getCustomModelDataComponent();
        model.setStrings(List.of(Oxidation.of(hits).customModelData));
        meta.setCustomModelDataComponent(model);
        blade.setItemMeta(meta);
    }
}
