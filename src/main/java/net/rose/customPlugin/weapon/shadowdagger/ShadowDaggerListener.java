package net.rose.customPlugin.weapon.shadowdagger;

import net.kyori.adventure.bossbar.BossBar;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.RightClick;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.spawn.AbilityZone;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

public final class ShadowDaggerListener extends AbilityListener<ShadowDagger> {

    private static final String THROW_ID = "shadow_dagger";
    private static final long THROW_COOLDOWN_MS = 25_000;

    private final ShadowDaggerEffect effect;

    public ShadowDaggerListener(WeaponContext context, ShadowDagger dagger, ShadowDaggerEffect effect) {
        super(context, dagger);
        this.effect = effect;
    }

    @Override
    protected boolean usesOffhand() {
        return false;
    }

    // Not ignoreCancelled: a click on air has no block to use, so Bukkit reports it as cancelled from the start.
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (!RightClick.isUse(event) || event.getHand() != EquipmentSlot.HAND) return;
        ItemStack held = event.getItem();
        if (!weapon.isWeapon(held)) return;

        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        if (limitDisabled(player, EquipmentSlot.HAND)) return;
        if (AbilityZone.contains(player)) return;
        if (RightClick.yieldsToBlock(event)) return;

        event.setCancelled(true);
        if (!ready(player, THROW_ID)) return;

        effect.throwDagger(player, held);
        startCooldown(player, THROW_ID, "Shadow Dagger", BossBar.Color.PURPLE, THROW_COOLDOWN_MS);
    }
}
