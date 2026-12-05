package net.rose.customPlugin.weapon.shadowdagger;

import net.kyori.adventure.bossbar.BossBar;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;

public final class ShadowDaggerListener extends AbilityListener<ShadowDagger> {

    private static final String THROW_ID = "shadow_dagger";
    private static final long THROW_COOLDOWN_MS = 25_000;

    private final ShadowDaggerEffect effect;

    public ShadowDaggerListener(WeaponContext context, ShadowDagger dagger, ShadowDaggerEffect effect) {
        super(context, dagger);
        this.effect = effect;
    }

    /** Offhand key (F) while holding the dagger throws it. The swap itself is always cancelled. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (limitDisabled(player, EquipmentSlot.HAND)) return; // the right-click it replaces had this check
        if (!ready(player, THROW_ID)) return;

        effect.throwDagger(player, player.getInventory().getItemInMainHand());
        startCooldown(player, THROW_ID, "Shadow Dagger", BossBar.Color.PURPLE, THROW_COOLDOWN_MS);
    }
}
