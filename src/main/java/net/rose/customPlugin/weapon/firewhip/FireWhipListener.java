package net.rose.customPlugin.weapon.firewhip;

import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.RightClick;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.spawn.AbilityZone;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

public final class FireWhipListener extends AbilityListener<FireWhip> {

    private static final String LASH_ID = "fire_whip";
    private static final long LASH_COOLDOWN_MS = 10_000;

    private final WhipLash lash;

    public FireWhipListener(WeaponContext context, FireWhip whip, WhipLash lash) {
        super(context, whip);
        this.lash = lash;
    }

    /** The whip is a right-click weapon, so F is left alone. */
    @Override
    protected boolean usesOffhand() {
        return false;
    }

    // Not ignoreCancelled: a click on air has no block to use, so Bukkit reports it as cancelled from the start.
    // What matters is whether another plugin denied using the item.
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (!RightClick.isUse(event) || event.getHand() != EquipmentSlot.HAND) return;
        if (!weapon.isWeapon(event.getItem())) return;

        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        if (AbilityZone.contains(player)) return; // abilities are off in the spawn zone
        if (RightClick.yieldsToBlock(event)) return; // chests, doors, buttons... still work like normal
        if (!ready(player, LASH_ID)) return; // the boss bar already shows the time left

        event.setCancelled(true);
        lash.crack(player);
        startCooldown(player, LASH_ID, "Fire Whip", BossBar.Color.RED, LASH_COOLDOWN_MS);
    }
}
