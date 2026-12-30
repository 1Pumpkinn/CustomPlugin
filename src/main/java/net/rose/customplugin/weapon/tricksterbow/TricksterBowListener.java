package net.rose.customplugin.weapon.tricksterbow;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.PrimedAbility;
import net.rose.customplugin.api.weapon.WeaponContext;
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
 * F: the next arrow applies a random negative effect. Passive: arrows have a {@value #SWAP_CHANCE_PERCENT}%
 * chance to swap two of a hit player's hotbar slots.
 */
public final class TricksterBowListener extends AbilityListener<TricksterBow> {

    private static final long SHOT_COOLDOWN_MS = 15_000;
    private static final int SWAP_CHANCE_PERCENT = 5;
    /** Hotbar slots only. */
    private static final int SWAP_SLOTS = 9;

    /** Possible effects. */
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
        this.shot = primedAbility("trickster_shot", "Trickster Shot", SHOT_COOLDOWN_MS);
        this.primedKey = key("trickster_primed_arrow");
        this.swapKey = key("trickster_swap_arrow");
    }

    /** F primes the next arrow. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (shot.prime(player)) player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1.6f);
    }

    /** Marks the arrow and starts cooldown. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player shooter)) return;
        if (!weapon.isWeapon(event.getBow())) return;
        if (!(event.getProjectile() instanceof AbstractArrow arrow)) return;
        arrow.getPersistentDataContainer().set(swapKey, PersistentDataType.BYTE, (byte) 1);
        if (!shot.spend(shooter)) return;

        arrow.getPersistentDataContainer().set(primedKey, PersistentDataType.BYTE, (byte) 1);
    }

    /** Applies a random effect. */
    @Override
    protected void onArrowHit(Player shooter, LivingEntity victim, AbstractArrow arrow, EntityDamageByEntityEvent event) {
        var tags = arrow.getPersistentDataContainer();
        if (tags.has(primedKey, PersistentDataType.BYTE)) curse(victim, arrow);
        if (tags.has(swapKey, PersistentDataType.BYTE)) trySwap(victim, arrow);
    }

    private void curse(LivingEntity victim, AbstractArrow arrow) {
        // once per arrow
        arrow.getPersistentDataContainer().remove(primedKey);

        Curse curse = CURSES.get(ThreadLocalRandom.current().nextInt(CURSES.size()));
        victim.addPotionEffect(curse.create());
        victim.getWorld().playSound(victim.getLocation(), Sound.ENTITY_WITCH_THROW, 1f, 0.8f);
    }

    /** Chance to swap two slots. */
    private void trySwap(LivingEntity victim, AbstractArrow arrow) {
        if (!(victim instanceof Player || victim instanceof Mannequin)) return;

        // once per arrow
        arrow.getPersistentDataContainer().remove(swapKey);
        if (ThreadLocalRandom.current().nextInt(100) >= SWAP_CHANCE_PERCENT) return;
        if (victim instanceof Player player) swapRandomSlots(player);
        else swapHands((Mannequin) victim); // mannequins swap hands
    }

    /** Swaps main hand and offhand. */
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

    /** Swaps a filled slot with a random one. */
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
        if (to >= from) to++; // any slot but from

        ItemStack first = inventory.getItem(from);
        ItemStack second = inventory.getItem(to);
        inventory.setItem(from, second);
        inventory.setItem(to, first);
        victim.updateInventory();
        victim.playSound(victim.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.8f);
    }
}
