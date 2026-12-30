package net.rose.customplugin.weapon.petalblade;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.RightClick;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.feature.spawn.AbilityZone;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

public final class PetalBladeListener extends AbilityListener<PetalBlade> implements PetalEffect.Callbacks {

    private static final String PETALS_ID = "petal_blade";
    private static final long PETALS_COOLDOWN_MS = 30_000;

    private final PetalEffect petals;

    public PetalBladeListener(WeaponContext context, PetalBlade blade, PetalEffect petals) {
        super(context, blade);
        this.petals = petals;
    }

    /** F summons the petals. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        summon(player);
    }

    // Not ignoreCancelled: air clicks arrive already cancelled.
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (!RightClick.isUse(event) || event.getHand() != EquipmentSlot.HAND) return;
        if (!weapon.isWeapon(event.getItem())) return;

        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        if (!petals.isActive(player)) return;
        if (AbilityZone.contains(player)) return; // no abilities in spawn

        if (RightClick.yieldsToBlock(event)) return; // let chests, doors etc. work
        event.setCancelled(true);
        petals.throwPetal(player);
    }

    @Override
    protected void onPlayerDeath(Player player) {
        petals.cancel(player);
        cooldowns.unprime(player, PETALS_ID);
    }

    /** Dropping ends the petals; cooldown continues. */
    @Override
    protected void onWeaponDropped(Player player) {
        if (!petals.isActive(player)) return;

        petals.cancel(player);
        cooldowns.unprime(player, PETALS_ID);
        cooldowns.start(player, PETALS_ID, "Petal Blade", PETALS_COOLDOWN_MS);
    }

    /** Quitting still costs the cooldown. */
    @Override
    protected void onPlayerQuit(Player player) {
        if (petals.isActive(player)) {
            petals.cancel(player);
            cooldowns.start(player, PETALS_ID, "Petal Blade", PETALS_COOLDOWN_MS);
        }
    }

    @Override
    public void onPetalsChanged(Player owner, int remaining) {
        cooldowns.updatePrimed(owner, PETALS_ID, primedTitle(remaining), (float) remaining / PetalEffect.PETAL_COUNT);
    }

    @Override
    public void onSwarmEnded(Player owner) {
        cooldowns.unprime(owner, PETALS_ID);
        cooldowns.start(owner, PETALS_ID, "Petal Blade", PETALS_COOLDOWN_MS);
    }

    private void summon(Player player) {
        if (cooldowns.isOnCooldown(player, PETALS_ID)) return; // boss bar shows time left
        if (petals.isActive(player)) return;

        petals.summon(player, this);
        cooldowns.prime(player, PETALS_ID, "Petal Blade");
        cooldowns.updatePrimed(player, PETALS_ID, primedTitle(PetalEffect.PETAL_COUNT), 1f);
    }

    private static Component primedTitle(int remaining) {
        return Component.text("Petal Blade - " + remaining + "/" + PetalEffect.PETAL_COUNT + " petals", NamedTextColor.WHITE);
    }
}
