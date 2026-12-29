package net.rose.customplugin.feature.prestige;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.api.damage.DeathMessages;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.registry.WeaponRegistry;
import net.rose.customplugin.api.weapon.CustomWeapon;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Trident;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/** Watches play for the goals the server's statistics don't cover: weapons used, ability kills, challenge kills. */
public final class PrestigeTracker implements Listener {

    private final Prestige prestige;
    private final WeaponRegistry registry;
    private final DeathMessages deaths;
    private final NamespacedKey firedWith;

    public PrestigeTracker(Prestige prestige, WeaponRegistry registry, DeathMessages deaths) {
        this.prestige = prestige;
        this.registry = registry;
        this.deaths = deaths;
        this.firedWith = new NamespacedKey(prestige.plugin, "fired_with");
    }

    /** Also called for every ability a weapon starts or primes. */
    public void used(Player player, CustomWeapon weapon) {
        if (weapon == null) return;
        PrestigeData data = prestige.data(player);
        if (data.usedWeapons.add(weapon.id())) prestige.store.save(data);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof LivingEntity)) return;
        // Ability damage names the attacker too, but whatever they hold then may not be what did it.
        if (TrueDamage.isTrueDamage(event.getEntity())) return;
        if (event.getDamager() instanceof Player player) {
            used(player, registry.weaponOf(player.getInventory().getItemInMainHand()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        used(event.getPlayer(), registry.weaponOf(event.getPlayer().getInventory().getItemInMainHand()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTotem(EntityResurrectEvent event) {
        EquipmentSlot hand = event.getHand();
        if (hand != null && event.getEntity() instanceof Player player) {
            used(player, registry.weaponOf(player.getInventory().getItem(hand)));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (event.getEntity() instanceof Player) tag(event.getProjectile(), event.getBow());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onThrow(ProjectileLaunchEvent event) {
        if (event.getEntity() instanceof Trident trident) tag(trident, trident.getItemStack());
    }

    private void tag(Entity projectile, ItemStack item) {
        CustomWeapon weapon = registry.weaponOf(item);
        if (weapon != null) projectile.getPersistentDataContainer().set(firedWith, PersistentDataType.STRING, weapon.id());
    }

    /** LOW: has to read the ability mark before DeathMessages (HIGH) takes it. */
    @EventHandler(priority = EventPriority.LOW)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) return;

        String mark = deaths.markedWeapon(victim, killer);
        boolean ability = mark != null || TrueDamage.isTrueDamage(victim);
        CustomWeapon weapon = null;
        if (mark != null) {
            for (CustomWeapon candidate : prestige.weapons.all()) {
                if (candidate.key().getKey().equals(mark)) weapon = candidate;
            }
        }
        if (weapon == null && event.getDamageSource().getDirectEntity() instanceof Projectile projectile) {
            String id = projectile.getPersistentDataContainer().get(firedWith, PersistentDataType.STRING);
            if (id != null) weapon = prestige.weapons.byId(id);
        }
        if (weapon == null) weapon = registry.weaponOf(killer.getInventory().getItemInMainHand());

        PrestigeData data = prestige.data(killer);
        if (ability) data.abilityKills++;
        if (weapon != null) {
            data.usedWeapons.add(weapon.id());
            prestige.rollChallenge(killer);
            if (data.challenge.contains(weapon.id()) && data.challengeDone.add(weapon.id())) {
                killer.sendMessage(Component.text("Prestige challenge: got a kill with " + weapon.displayName() + " ("
                        + data.challengeDone.size() + "/" + data.challenge.size() + ")", NamedTextColor.GOLD));
            }
        }
        prestige.store.save(data);
    }
}
