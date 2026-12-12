package net.rose.customPlugin.weapon.soultotem;

import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.OffhandRouter;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.target.Targets;
import net.rose.customPlugin.spawn.AbilityZone;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Soul Totem. Passive: every player kill while the totem is in a hand adds half a heart of max health, up to 15 hearts
 * in all (kept on the player, lost on death). F: players near the holder lose 1 heart of max health each and the
 * holder gains 1 per player, for 30 seconds.
 *
 * <p>All max health changes are transient attribute modifiers, re-applied every few ticks from the state kept here, so
 * nothing is saved on the player and a restart can never leave extra hearts behind.
 */
public final class SoulTotemListener extends AbilityListener<SoulTotem> {

    private static final String DRAIN_ID = "soul_drain";
    private static final long DRAIN_COOLDOWN_MS = 60_000;
    private static final long DRAIN_DURATION_MS = 30_000;
    private static final double DRAIN_RADIUS = 8.0;
    private static final double HEART = 2.0;
    private static final double KILL_BONUS = 1.0;
    private static final double MAX_TOTAL_HEALTH = 30.0;
    private static final double MIN_VICTIM_HEALTH = 6.0;

    private final NamespacedKey killsTag;
    private final NamespacedKey killsKey;
    private final NamespacedKey gainKey;
    private final NamespacedKey drainKey;
    private final BukkitTask syncTask;
    private final OffhandRouter router;

    private final Map<UUID, Timed> gains = new HashMap<>();
    private final Map<UUID, Timed> drains = new HashMap<>();

    private record Timed(double amount, long until) {
    }

    public SoulTotemListener(WeaponContext context, SoulTotem weapon) {
        super(context, weapon);
        this.router = context.offhand();
        this.killsTag = key("soul_totem_bonus");
        this.killsKey = key("soul_totem_kills");
        this.gainKey = key("soul_totem_gain");
        this.drainKey = key("soul_totem_drain");
        this.syncTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::syncAll, 10L, 10L);
    }

    private boolean holding(Player player) {
        // A totem the weapon limit disabled gives no hearts, held or not.
        return (weapon.isWeapon(player.getInventory().getItemInMainHand())
                && !limitDisabled(player, EquipmentSlot.HAND))
                || (weapon.isWeapon(player.getInventory().getItemInOffHand())
                && !limitDisabled(player, EquipmentSlot.OFF_HAND));
    }

    private double storedBonus(Player player) {
        return player.getPersistentDataContainer().getOrDefault(killsTag, PersistentDataType.DOUBLE, 0.0);
    }

    /**
     * F with the totem in the OFFHAND (where a totem is normally carried) and nothing custom in the main hand: the
     * press drains souls instead of swapping the totem into the main hand. A custom weapon in the main hand takes the
     * key first and passes it on to the offhand totem when it could not use it (see AbilityListener).
     */
    @EventHandler(ignoreCancelled = true)
    public void onOffhandSwap(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        PlayerInventory inventory = player.getInventory();
        if (!weapon.isWeapon(inventory.getItemInOffHand())) return;
        if (router.isCustomWeapon(inventory.getItemInMainHand())) return;
        if (router.isOffhandBlocked(player)) return; // the weapon limit disabled it

        event.setCancelled(true);
        if (AbilityZone.contains(player)) return; // abilities are off in the spawn zone
        onOffhand(player, player.isSneaking());
    }

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (!ready(player, DRAIN_ID)) return;

        long until = System.currentTimeMillis() + DRAIN_DURATION_MS;
        int drained = 0;
        for (Entity entity : player.getNearbyEntities(DRAIN_RADIUS, DRAIN_RADIUS, DRAIN_RADIUS)) {
            if (!Targets.isValidTarget(player, entity)) continue; // players, mobs and mannequins
            LivingEntity victim = (LivingEntity) entity;
            AttributeInstance health = victim.getAttribute(Attribute.MAX_HEALTH);
            if (health == null || health.getValue() < MIN_VICTIM_HEALTH) continue;

            drains.put(victim.getUniqueId(), new Timed(HEART, until));
            victim.getWorld().spawnParticle(Particle.SOUL, victim.getLocation().add(0, 1, 0), 15, 0.3, 0.5, 0.3, 0.05);
            if (victim instanceof Player victimPlayer) {
                victimPlayer.sendActionBar(Component.text("Your soul is being drained", NamedTextColor.AQUA));
                sync(victimPlayer);
            } else {
                syncDrain(victim);
            }
            drained++;
        }

        if (drained == 0) {
            player.sendActionBar(Component.text("No one is close enough", NamedTextColor.RED));
            return;
        }

        gains.put(player.getUniqueId(), new Timed(HEART * drained, until));
        sync(player);
        AttributeInstance own = player.getAttribute(Attribute.MAX_HEALTH);
        if (own != null) player.setHealth(Math.min(own.getValue(), player.getHealth() + HEART * drained));

        startCooldown(player, DRAIN_ID, "Soul Drain", BossBar.Color.BLUE, DRAIN_COOLDOWN_MS);
        player.getWorld().playSound(player.getLocation(), Sound.PARTICLE_SOUL_ESCAPE, 1.0f, 0.8f);
        player.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, player.getLocation().add(0, 1, 0), 30, 0.5, 0.8, 0.5, 0.05);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKill(PlayerDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null || killer.equals(event.getEntity()) || !holding(killer)) return;
        if (AbilityZone.blocks(killer, event.getEntity())) return; // abilities are off in the spawn zone

        AttributeInstance health = killer.getAttribute(Attribute.MAX_HEALTH);
        if (health == null) return;
        double cap = Math.max(0.0, MAX_TOTAL_HEALTH - health.getBaseValue());
        double bonus = Math.min(cap, storedBonus(killer) + KILL_BONUS);
        killer.getPersistentDataContainer().set(killsTag, PersistentDataType.DOUBLE, bonus);

        sync(killer);
        killer.sendActionBar(Component.text("Soul Totem: +" + (bonus / HEART) + " hearts", NamedTextColor.AQUA));
    }

    private void syncAll() {
        long now = System.currentTimeMillis();
        gains.values().removeIf(timed -> timed.until() <= now);
        // Mobs and mannequins are not synced with the players: apply or lift their drain here.
        for (Map.Entry<UUID, Timed> entry : new java.util.ArrayList<>(drains.entrySet())) {
            if (!(Bukkit.getEntity(entry.getKey()) instanceof LivingEntity living) || living instanceof Player) continue;
            syncDrain(living);
        }
        drains.values().removeIf(timed -> timed.until() <= now);
        for (Player player : plugin.getServer().getOnlinePlayers()) sync(player);
    }

    /** Sets the drain modifier on a mob or mannequin from the state kept here (0 once it has run out). */
    private void syncDrain(LivingEntity victim) {
        AttributeInstance health = victim.getAttribute(Attribute.MAX_HEALTH);
        if (health == null) return;
        Timed drain = drains.get(victim.getUniqueId());
        boolean active = drain != null && drain.until() > System.currentTimeMillis();
        set(health, drainKey, active ? -drain.amount() : 0.0);
        if (victim.getHealth() > health.getValue()) victim.setHealth(health.getValue());
    }

    /** Sets the player's three modifiers (kill hearts while holding, drain gain, drain loss) from the state kept here. */
    private void sync(Player player) {
        AttributeInstance health = player.getAttribute(Attribute.MAX_HEALTH);
        if (health == null) return;

        UUID id = player.getUniqueId();
        long now = System.currentTimeMillis();
        Timed gain = gains.get(id);
        Timed drain = drains.get(id);
        double kills = holding(player) ? storedBonus(player) : 0.0;

        set(health, killsKey, kills);
        set(health, gainKey, gain != null && gain.until() > now ? gain.amount() : 0.0);
        set(health, drainKey, drain != null && drain.until() > now ? -drain.amount() : 0.0);

        if (player.getHealth() > health.getValue()) player.setHealth(health.getValue());
    }

    private static void set(AttributeInstance attribute, NamespacedKey key, double amount) {
        AttributeModifier current = null;
        for (AttributeModifier modifier : attribute.getModifiers()) {
            if (modifier.getKey().equals(key)) {
                current = modifier;
                break;
            }
        }
        if (current != null && current.getAmount() == amount) return;
        if (current != null) attribute.removeModifier(current);
        if (amount != 0.0) {
            attribute.addTransientModifier(new AttributeModifier(key, amount, AttributeModifier.Operation.ADD_NUMBER));
        }
    }

    /** Dying loses the hearts: the kill bonus and any drain going on either way. */
    @Override
    protected void onPlayerDeath(Player player) {
        player.getPersistentDataContainer().remove(killsTag);
        gains.remove(player.getUniqueId());
        drains.remove(player.getUniqueId());
        sync(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        gains.remove(player.getUniqueId());
        drains.remove(player.getUniqueId());
    }

    public void shutdown() {
        syncTask.cancel();
        gains.clear();
        for (UUID id : drains.keySet()) {
            if (!(Bukkit.getEntity(id) instanceof LivingEntity living) || living instanceof Player) continue;
            AttributeInstance health = living.getAttribute(Attribute.MAX_HEALTH);
            if (health != null) set(health, drainKey, 0.0);
        }
        drains.clear();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            AttributeInstance health = player.getAttribute(Attribute.MAX_HEALTH);
            if (health == null) continue;
            set(health, killsKey, 0.0);
            set(health, gainKey, 0.0);
            set(health, drainKey, 0.0);
        }
    }
}
