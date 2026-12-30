package net.rose.customplugin.weapon.copperblade;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.target.Targets;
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
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Passive: every {@value Oxidation#HITS_PER_STAGE} fully charged hits oxidize the blade one stage.
 * F: strikes nearby players with lightning plus stage debuffs, then resets to plain copper.
 */
public final class CopperBladeListener extends AbilityListener<CopperBlade> {

    private static final String ABILITY_ID = "copper_discharge";
    private static final long COOLDOWN_MS = 60_000;
    private static final double RADIUS = 8.0;
    private static final double LIGHTNING_DAMAGE = 4.0; // true damage, 2 hearts

    /** Attack cooldown above this counts as fully charged. */
    private static final float FULL_CHARGE = 0.9f;

    private final NamespacedKey hitsKey;
    /** Charge of each player's latest swing. */
    private final Map<UUID, Float> swingCharge = new HashMap<>();

    public CopperBladeListener(WeaponContext context, CopperBlade blade) {
        super(context, blade);
        this.hitsKey = key("copper_blade_hits");
    }

    /** Read here because the damage event runs after the charge resets. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPreAttack(PrePlayerAttackEntityEvent event) {
        Player player = event.getPlayer();
        swingCharge.put(player.getUniqueId(), player.getAttackCooldown());
    }

    @Override
    protected void onPlayerQuit(Player player) {
        swingCharge.remove(player.getUniqueId());
    }

    @Override
    protected void onMeleeHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event) {
        Float charge = swingCharge.remove(attacker.getUniqueId());
        if (charge == null || charge < FULL_CHARGE) return;

        ItemStack blade = attacker.getInventory().getItemInMainHand();
        int hits = hits(blade);
        if (hits >= Oxidation.MAX_HITS) return; // fully oxidized

        hits++;
        setHits(blade, hits);
        Oxidation stage = Oxidation.of(hits);

        if (hits % Oxidation.HITS_PER_STAGE == 0) {
            Location chest = attacker.getLocation().add(0, 1.0, 0);
            attacker.getWorld().playSound(chest, Sound.ITEM_AXE_SCRAPE, 1.0f, 0.7f);
            attacker.getWorld().spawnParticle(Particle.SCRAPE, chest, 20, 0.4, 0.6, 0.4, 0);
        }
    }

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (onCooldown(player, ABILITY_ID)) return; // boss bar shows time left

        // May be in the offhand if the main-hand weapon passed F on.
        ItemStack blade = player.getInventory().getItemInMainHand();
        if (!weapon.isWeapon(blade)) blade = player.getInventory().getItemInOffHand();
        if (!weapon.isWeapon(blade)) return;

        // Players and mannequins only, unlike most abilities.
        List<LivingEntity> targets = player.getWorld().getNearbyLivingEntities(player.getLocation(), RADIUS).stream()
                .filter(target -> target instanceof Player || target instanceof Mannequin)
                .filter(target -> Targets.canTarget(player, target))
                .filter(target -> target.getLocation().distanceSquared(player.getLocation()) <= RADIUS * RADIUS)
                .toList();
        if (targets.isEmpty()) {
            // no targets: keep cooldown and oxidation
            player.sendActionBar(Component.text("No players nearby", NamedTextColor.GRAY));
            return;
        }

        Oxidation stage = Oxidation.of(hits(blade));
        // Reset before dealing damage, in case a strike has side effects.
        setHits(blade, 0);
        startCooldown(player, ABILITY_ID, "Discharge", COOLDOWN_MS);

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
        // Visual bolt; damage is dealt here for kill credit.
        target.getWorld().strikeLightningEffect(target.getLocation());
        markDeath(target, owner);
        TrueDamage.of(LIGHTNING_DAMAGE).attacker(owner).type(DamageType.LIGHTNING_BOLT).apply(target);
    }

    private int hits(ItemStack blade) {
        return blade.getItemMeta().getPersistentDataContainer().getOrDefault(hitsKey, PersistentDataType.INTEGER, 0);
    }

    /** Saves the hit count and updates the texture. */
    private void setHits(ItemStack blade, int hits) {
        ItemMeta meta = blade.getItemMeta();
        meta.getPersistentDataContainer().set(hitsKey, PersistentDataType.INTEGER, hits);
        CustomModelDataComponent model = meta.getCustomModelDataComponent();
        model.setStrings(List.of(Oxidation.of(hits).customModelData));
        meta.setCustomModelDataComponent(model);
        blade.setItemMeta(meta);
    }
}
