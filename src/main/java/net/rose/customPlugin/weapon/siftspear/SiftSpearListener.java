package net.rose.customPlugin.weapon.siftspear;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class SiftSpearListener extends AbilityListener<SiftSpear> {

    private static final String RECALL_ID = "sift_recall";
    private static final String RECALL_LABEL = "Sift Recall";
    private static final long RECALL_COOLDOWN_MS = 30_000;
    private static final int HITS_PER_MARK = 1;

    private final SiftMarks marks;
    private final SiftRecall recall;
    private final Map<UUID, Integer> hits = new HashMap<>();

    public SiftSpearListener(WeaponContext context, SiftSpear spear, SiftMarks marks, SiftRecall recall) {
        super(context, spear);
        this.marks = marks;
        this.recall = recall;
    }

    /** F sets the anchor; F again within the window returns to it. The cooldown starts once the anchor is gone. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (recall.isAnchored(player)) {
            if (recall.activate(player)) endRecall(player);
            else consumedOffhand(player); // the teleport was refused: keep the anchor
            return;
        }
        if (!ready(player, RECALL_ID)) return;

        cooldowns.prime(player, RECALL_ID, RECALL_LABEL, BossBar.Color.BLUE);
        recall.anchor(player,
                seconds -> cooldowns.updatePrimed(player, RECALL_ID,
                        Component.text(RECALL_LABEL + " - return within " + seconds + "s", NamedTextColor.WHITE),
                        seconds / (float) SiftRecall.WINDOW_SECONDS),
                () -> endRecall(player));
    }

    private void endRecall(Player player) {
        recall.clear(player);
        cooldowns.unprime(player, RECALL_ID);
        startCooldown(player, RECALL_ID, RECALL_LABEL, BossBar.Color.BLUE, RECALL_COOLDOWN_MS);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onStab(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (TrueDamage.isTrueDamage(event.getEntity())) return; // another ability's damage, not a stab
        if (!Targets.isValidTarget(attacker, event.getEntity())) return;
        if (!weapon.isWeapon(attacker.getInventory().getItemInMainHand())) return;
        if (limitDisabled(attacker, EquipmentSlot.HAND)) return;

        if (hits.merge(attacker.getUniqueId(), 1, Integer::sum) < HITS_PER_MARK) return;
        hits.remove(attacker.getUniqueId());

        LivingEntity victim = (LivingEntity) event.getEntity();
        if (event.getFinalDamage() < victim.getHealth()) marks.mark(attacker, victim);
    }

    @EventHandler
    public void onTargetDeath(EntityDeathEvent event) {
        marks.forgetTarget(event.getEntity().getUniqueId());
    }

    /** A mob that despawned or was removed loses its mark; one that only unloaded with its chunk keeps it. */
    @EventHandler
    public void onTargetRemoved(EntityRemoveEvent event) {
        if (event.getCause() == EntityRemoveEvent.Cause.UNLOAD || event.getCause() == EntityRemoveEvent.Cause.PLAYER_QUIT) return;
        marks.forgetTarget(event.getEntity().getUniqueId());
    }

    @Override
    protected void onWeaponDropped(Player player) {
        if (recall.isAnchored(player)) endRecall(player);
    }

    @Override
    protected void onPlayerDeath(Player player) {
        forget(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        forget(player);
        marks.forgetTarget(player.getUniqueId()); // team entries are saved by name, so never leave one behind
    }

    private void forget(Player player) {
        if (recall.isAnchored(player)) endRecall(player); // dying or relogging doesn't skip the cooldown
        hits.remove(player.getUniqueId());
        marks.forgetOwner(player.getUniqueId());
    }
}
