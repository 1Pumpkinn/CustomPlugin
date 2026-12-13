package net.rose.customPlugin.weapon.tricksterbow;

import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.PrimedAbility;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.target.Targets;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Trickster Bow: the offhand key (F) primes the next arrow. That arrow inflicts one random negative potion effect on
 * whatever it hits (players and mobs). Unprimed arrows are plain arrows. Hits and arrows stay normal damage: only the
 * effect is the ability.
 *
 * <p>Passive: every arrow shot from the bow has a {@value #SWAP_CHANCE_PERCENT}% chance, when it hits a player, to swap
 * two of that player's hotbar slots (one slot with another, never the whole hotbar or inventory).
 */
public final class TricksterBowListener extends AbilityListener<TricksterBow> {

    private static final long SHOT_COOLDOWN_MS = 15_000;
    private static final int SWAP_CHANCE_PERCENT = 5;
    /** Hotbar only: slots 0-8. The main inventory, armor and the offhand are never swapped. */
    private static final int SWAP_SLOTS = 9;

    /** One of these is picked per primed arrow. */
    private record Curse(PotionEffectType type, int seconds, int amplifier) {
        PotionEffect create() {
            return new PotionEffect(type, seconds * 20, amplifier);
        }
    }

    private static final List<Curse> CURSES = List.of(
            new Curse(PotionEffectType.SLOWNESS, 6, 1),
            new Curse(PotionEffectType.WEAKNESS, 8, 1),
            new Curse(PotionEffectType.BLINDNESS, 4, 0),
            new Curse(PotionEffectType.NAUSEA, 6, 0),
            new Curse(PotionEffectType.MINING_FATIGUE, 8, 1),
            new Curse(PotionEffectType.HUNGER, 8, 1),
            new Curse(PotionEffectType.POISON, 4, 0),
            new Curse(PotionEffectType.DARKNESS, 6, 0));

    private final PrimedAbility shot;
    private final NamespacedKey primedKey;
    private final NamespacedKey swapKey;

    public TricksterBowListener(WeaponContext context, TricksterBow bow) {
        super(context, bow);
        this.shot = primedAbility("trickster_shot", "Trickster Shot", BossBar.Color.RED, SHOT_COOLDOWN_MS);
        this.primedKey = key("trickster_primed_arrow");
        this.swapKey = key("trickster_swap_arrow");
    }

    /** Offhand key (F) while holding the Trickster Bow primes the next arrow. The swap itself is always cancelled. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (shot.prime(player)) player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1.6f);
    }

    /** The next arrow after priming is marked; spending the priming starts the cooldown. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player shooter)) return;
        if (!weapon.isWeapon(event.getBow())) return;
        if (!(event.getProjectile() instanceof AbstractArrow arrow)) return;
        arrow.getPersistentDataContainer().set(swapKey, PersistentDataType.BYTE, (byte) 1);
        if (!shot.spend(shooter)) return;

        arrow.getPersistentDataContainer().set(primedKey, PersistentDataType.BYTE, (byte) 1);
    }

    /** A marked arrow that damages a valid target inflicts one random negative effect on it. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArrowHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof AbstractArrow arrow)) return;
        if (!arrow.getPersistentDataContainer().has(primedKey, PersistentDataType.BYTE)) return;
        if (!(arrow.getShooter() instanceof Player shooter)) return;
        if (!(event.getEntity() instanceof LivingEntity victim)) return;
        if (!Targets.isValidTarget(shooter, victim)) return;

        // One effect per arrow: unmark it so a piercing or re-hitting arrow does not curse twice.
        arrow.getPersistentDataContainer().remove(primedKey);

        Curse curse = CURSES.get(ThreadLocalRandom.current().nextInt(CURSES.size()));
        victim.addPotionEffect(curse.create());
        victim.getWorld().playSound(victim.getLocation(), Sound.ENTITY_WITCH_THROW, 1f, 0.8f);
    }

    /** Passive: an arrow from the bow that damages a player has a small chance to swap two of their slots. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArrowSwap(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof AbstractArrow arrow)) return;
        if (!arrow.getPersistentDataContainer().has(swapKey, PersistentDataType.BYTE)) return;
        if (!(arrow.getShooter() instanceof Player shooter)) return;
        if (!(event.getEntity() instanceof Player || event.getEntity() instanceof Mannequin)) return;
        LivingEntity victim = (LivingEntity) event.getEntity();
        if (!Targets.isValidTarget(shooter, victim)) return;

        // One roll per arrow, so a piercing arrow does not get several chances.
        arrow.getPersistentDataContainer().remove(swapKey);
        if (ThreadLocalRandom.current().nextInt(100) >= SWAP_CHANCE_PERCENT) return;
        if (victim instanceof Player player) swapRandomSlots(player);
        else swapHands((Mannequin) victim); // no hotbar: it swaps what is in its hands
    }

    /** A mannequin has no hotbar, so its slots are its main hand and offhand: they trade places. */
    private static void swapHands(Mannequin victim) {
        EntityEquipment equipment = victim.getEquipment();
        if (equipment == null) return;
        ItemStack main = equipment.getItemInMainHand();
        ItemStack off = equipment.getItemInOffHand();
        if (main.isEmpty() && off.isEmpty()) return;
        equipment.setItemInMainHand(off);
        equipment.setItemInOffHand(main);
        victim.getWorld().playSound(victim.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.8f);
    }

    /** Swaps one filled slot with another random slot (which may be empty) in the hotbar. */
    private static void swapRandomSlots(Player victim) {
        PlayerInventory inventory = victim.getInventory();
        List<Integer> filled = new ArrayList<>();
        for (int slot = 0; slot < SWAP_SLOTS; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack != null && !stack.isEmpty()) filled.add(slot);
        }
        if (filled.isEmpty()) return;

        ThreadLocalRandom random = ThreadLocalRandom.current();
        int from = filled.get(random.nextInt(filled.size()));
        int to = random.nextInt(SWAP_SLOTS - 1);
        if (to >= from) to++; // any slot but `from`

        ItemStack first = inventory.getItem(from);
        ItemStack second = inventory.getItem(to);
        inventory.setItem(from, second);
        inventory.setItem(to, first);
        victim.updateInventory();
        victim.playSound(victim.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.8f);
    }
}
