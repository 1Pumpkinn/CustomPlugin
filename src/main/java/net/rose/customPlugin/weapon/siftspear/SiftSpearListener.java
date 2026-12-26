package net.rose.customPlugin.weapon.siftspear;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityRemoveEvent;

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
    private final SiftVortex vortex;
    private final Map<UUID, Integer> hits = new HashMap<>();

    public SiftSpearListener(WeaponContext context, SiftSpear spear, SiftMarks marks, SiftRecall recall) {
        super(context, spear);
        this.marks = marks;
        this.recall = recall;
        this.vortex = new SiftVortex(plugin, cooldowns, deaths, spear, marks); // tracked cooldowns
        context.onDisable(vortex::shutdown);
    }

    /** Sneak + F charges the vortex ({@link SiftVortex}). Otherwise F sets the anchor; F again within the window returns to it. The cooldown starts once the anchor is gone. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (vortex.isCharging(player)) {
            markOffhandUsed(player);
            return;
        }
        if (sneaking) {
            if (wields(player)) vortex.charge(player, this::wields);
            return;
        }
        if (recall.isAnchored(player)) {
            if (recall.activate(player)) endRecall(player);
            else markOffhandUsed(player); // the teleport was refused: keep the anchor
            return;
        }
        if (onCooldown(player, RECALL_ID)) return;

        cooldowns.prime(player, RECALL_ID, RECALL_LABEL);
        recall.anchor(player,
                seconds -> cooldowns.updatePrimed(player, RECALL_ID,
                        Component.text(RECALL_LABEL + " - return within " + seconds + "s", NamedTextColor.WHITE),
                        seconds / (float) SiftRecall.WINDOW_SECONDS),
                () -> endRecall(player));
    }

    private void endRecall(Player player) {
        recall.clear(player);
        cooldowns.unprime(player, RECALL_ID);
        startCooldown(player, RECALL_ID, RECALL_LABEL, RECALL_COOLDOWN_MS);
    }

    @Override
    protected void onMeleeHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event) {
        if (hits.merge(attacker.getUniqueId(), 1, Integer::sum) < HITS_PER_MARK) return;
        hits.remove(attacker.getUniqueId());

        if (event.getFinalDamage() < victim.getHealth()) marks.mark(attacker, victim);
    }

    @EventHandler
    public void onTargetDeath(EntityDeathEvent event) {
        marks.clearMarksOn(event.getEntity().getUniqueId());
    }

    /** A mob that despawned or was removed loses its mark; one that only unloaded with its chunk keeps it. */
    @EventHandler
    public void onTargetRemoved(EntityRemoveEvent event) {
        if (event.getCause() == EntityRemoveEvent.Cause.UNLOAD || event.getCause() == EntityRemoveEvent.Cause.PLAYER_QUIT) return;
        marks.clearMarksOn(event.getEntity().getUniqueId());
    }

    @Override
    protected void onWeaponDropped(Player player) {
        vortex.cancelCharge(player);
        if (recall.isAnchored(player)) endRecall(player);
    }

    @Override
    protected void onPlayerDeath(Player player) {
        forget(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        forget(player);
        marks.clearMarksOn(player.getUniqueId()); // team entries are saved by name, so never leave one behind
    }

    private void forget(Player player) {
        vortex.cancelCharge(player);
        if (recall.isAnchored(player)) endRecall(player); // dying or relogging doesn't skip the cooldown
        hits.remove(player.getUniqueId());
        marks.clearMarksBy(player.getUniqueId());
    }
}
