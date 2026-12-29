package net.rose.customplugin.weapon.titanaxe;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Passive of the Titan Axe: {@value #CRITS_NEEDED} critical hits in a row on the same player or mob turn the user into a
 * titan for 20 seconds, with double size and double max health. A non-critical hit with the axe resets the count, a crit
 * on someone else starts a new count at 1, and the target dying clears it. Health is scaled with the
 * maximum (half health stays half health), both when the form starts and when it ends, so it is never a free heal.
 * The form lasts even if the axe is put away; dying, dropping the axe or leaving ends it. The cooldown starts with the
 * form, and crits during it don't count.
 */
public final class TitanAxeListener extends AbilityListener<TitanAxe> {

    private static final String TITAN_ID = "titan_form";
    private static final String CRITS_ID = "titan_crits";
    private static final long TITAN_COOLDOWN_MS = 120_000;
    private static final long TITAN_DURATION_TICKS = 20 * 20;
    private static final int CRITS_NEEDED = 3;

    /** Each attacker's run of crits and who it is on. */
    private final Map<UUID, Streak> crits = new HashMap<>();
    /** The task that ends each running form. */
    private final Map<UUID, BukkitTask> titans = new HashMap<>();
    private final NamespacedKey sizeKey = key("titan_size");
    private final NamespacedKey healthKey = key("titan_health");

    private record Streak(UUID target, int count) {
    }

    public TitanAxeListener(WeaponContext context, TitanAxe axe) {
        super(context, axe);
    }

    /** No F ability, so F swaps hands as usual. */
    @Override
    protected boolean usesOffhand() {
        return false;
    }

    @Override
    protected void onMeleeHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event) {
        if (event.getFinalDamage() <= 0) return; // blocked: neither counts nor resets
        UUID id = attacker.getUniqueId();
        if (onCooldown(attacker, TITAN_ID)) return;
        if (!event.isCritical()) {
            clearStreak(attacker);
            return;
        }

        Streak streak = crits.get(id);
        int count = streak != null && streak.target().equals(victim.getUniqueId())
                ? Math.min(CRITS_NEEDED, streak.count() + 1) : 1;
        crits.put(id, new Streak(victim.getUniqueId(), count));
        if (count < CRITS_NEEDED) {
            showCrits(attacker, count);
            return;
        }
        clearStreak(attacker);
        transform(attacker);
    }

    /** The count, as a boss bar (the action bar belongs to the combat timer). */
    private void showCrits(Player player, int count) {
        cooldowns.prime(player, CRITS_ID, "Titan Crits");
        cooldowns.updatePrimed(player, CRITS_ID,
                Component.text("Titan Crits - " + count + "/" + CRITS_NEEDED, NamedTextColor.WHITE),
                (float) count / CRITS_NEEDED);
    }

    private void clearStreak(Player player) {
        crits.remove(player.getUniqueId());
        cooldowns.unprime(player, CRITS_ID);
    }

    /** A streak ends with its target, so it can't carry on after a respawn. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onTargetDeath(EntityDeathEvent event) {
        UUID dead = event.getEntity().getUniqueId();
        crits.entrySet().removeIf(entry -> {
            if (!entry.getValue().target().equals(dead)) return false;
            Player attacker = plugin.getServer().getPlayer(entry.getKey());
            if (attacker != null) cooldowns.unprime(attacker, CRITS_ID);
            return true;
        });
    }

    private void transform(Player player) {
        startCooldown(player, TITAN_ID, "Titan Form", TITAN_COOLDOWN_MS);

        double fraction = healthFraction(player);
        add(player, Attribute.SCALE, sizeKey);
        add(player, Attribute.MAX_HEALTH, healthKey);
        setHealthFraction(player, fraction);

        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 1f, 0.7f);
        player.getWorld().spawnParticle(Particle.POOF, player.getLocation().add(0, 1.5, 0), 40, 0.6, 1.2, 0.6, 0.05);

        titans.put(player.getUniqueId(),
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> end(player), TITAN_DURATION_TICKS));
    }

    private void end(Player player) {
        BukkitTask task = titans.remove(player.getUniqueId());
        if (task == null) return;
        task.cancel();

        double fraction = healthFraction(player);
        remove(player, Attribute.SCALE, sizeKey);
        remove(player, Attribute.MAX_HEALTH, healthKey);
        if (!player.isDead()) setHealthFraction(player, fraction);
    }

    /** Ends every titan form; call from onDisable. */
    public void endAll() {
        for (UUID id : new ArrayList<>(titans.keySet())) {
            Player player = plugin.getServer().getPlayer(id);
            if (player != null) end(player);
        }
        titans.clear();
        crits.clear();
    }

    private static double healthFraction(Player player) {
        AttributeInstance max = player.getAttribute(Attribute.MAX_HEALTH);
        return max == null ? 1.0 : player.getHealth() / max.getValue();
    }

    private static void setHealthFraction(Player player, double fraction) {
        AttributeInstance max = player.getAttribute(Attribute.MAX_HEALTH);
        if (max != null) player.setHealth(Math.min(max.getValue(), fraction * max.getValue()));
    }

    /** Doubles the attribute. */
    private static void add(Player player, Attribute attribute, NamespacedKey key) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null || instance.getModifier(key) != null) return;
        instance.addTransientModifier(new AttributeModifier(
                key, 1.0, AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
    }

    private static void remove(Player player, Attribute attribute, NamespacedKey key) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) instance.removeModifier(key);
    }

    @Override
    protected void onWeaponDropped(Player player) {
        clearStreak(player);
        end(player);
    }

    @Override
    protected void onPlayerDeath(Player player) {
        clearStreak(player);
        end(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        clearStreak(player);
        end(player);
    }
}
