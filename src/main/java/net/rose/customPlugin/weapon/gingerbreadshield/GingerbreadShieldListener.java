package net.rose.customPlugin.weapon.gingerbreadshield;

import io.papermc.paper.event.player.PlayerItemCooldownEvent;
import net.kyori.adventure.bossbar.BossBar;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.OffhandRouter;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.spawn.AbilityZone;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerToggleSprintEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Gingerbread Shield.
 * <ul>
 *   <li>F: places a gingerbread wall in front of the player. Tapping F twice moves the shield between the main hand
 *       and the offhand instead.</li>
 *   <li>Passive: whenever the shield is disabled, crumbs spill on the ground (enemies on them are slowed and can't
 *       sprint) and the shield stays disabled 20% longer.</li>
 * </ul>
 */
public final class GingerbreadShieldListener extends AbilityListener<GingerbreadShield> {

    private static final String WALL_ID = "gingerbread_wall";
    static final long WALL_COOLDOWN_MS = 30_000;
    private static final double DISABLE_EXTRA = 0.2;
    /** Longest wait between two F taps. Short, so the wall appears quickly after a single tap. */
    private static final int TAP_WINDOW_TICKS = 6;
    private static final int TAPS_TO_SWAP = 2;

    private final OffhandRouter router;
    private final GingerbreadWalls walls;
    private final CrumbPatches crumbs;
    private final Map<UUID, Taps> taps = new HashMap<>();

    /** F presses on the shield: how many so far, and the wait that decides what they mean. */
    private static final class Taps {
        private int count;
        private BukkitTask wait;
    }

    public GingerbreadShieldListener(WeaponContext context, GingerbreadShield weapon) {
        super(context, weapon);
        this.router = context.offhand();
        this.walls = new GingerbreadWalls(plugin);
        this.crumbs = new CrumbPatches(plugin);
    }

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (!weapon.isWeapon(player.getInventory().getItemInMainHand())) {
            placeWall(player);
            return;
        }
        // Wall on cooldown and another weapon in the offhand: that weapon gets the key.
        if (!ready(player, WALL_ID) && router.isCustomWeapon(player.getInventory().getItemInOffHand())) return;
        tap(player, EquipmentSlot.HAND);
    }

    /** F with the shield in the OFFHAND and nothing custom in the main hand. */
    @EventHandler(ignoreCancelled = true)
    public void onOffhandPress(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        PlayerInventory inventory = player.getInventory();
        if (!weapon.isWeapon(inventory.getItemInOffHand())) return;
        if (weapon.isWeapon(inventory.getItemInMainHand())) return;
        if (router.isCustomWeapon(inventory.getItemInMainHand())) return;

        event.setCancelled(true);
        if (AbilityZone.contains(player)) return; // abilities are off in the spawn zone
        if (limitDisabled(player, EquipmentSlot.OFF_HAND)) return;
        tap(player, EquipmentSlot.OFF_HAND);
    }

    private void tap(Player player, EquipmentSlot hand) {
        consumedOffhand(player); // the press is spent here, so a weapon in the other hand stays out of it
        Taps state = taps.computeIfAbsent(player.getUniqueId(), id -> new Taps());
        if (state.wait != null) state.wait.cancel();
        state.count++;

        if (state.count >= TAPS_TO_SWAP) {
            clearTaps(player);
            PlayerInventory inventory = player.getInventory();
            ItemStack main = inventory.getItemInMainHand();
            inventory.setItemInMainHand(inventory.getItemInOffHand());
            inventory.setItemInOffHand(main);
            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 1.0f, 1.2f);
            return;
        }

        state.wait = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            taps.remove(player.getUniqueId());
            if (!player.isOnline() || player.isDead()) return;
            ItemStack held = hand == EquipmentSlot.HAND
                    ? player.getInventory().getItemInMainHand()
                    : player.getInventory().getItemInOffHand();
            if (weapon.isWeapon(held)) placeWall(player);
        }, TAP_WINDOW_TICKS);
    }

    private void clearTaps(Player player) {
        Taps state = taps.remove(player.getUniqueId());
        if (state != null && state.wait != null) state.wait.cancel();
    }

    private void placeWall(Player player) {
        if (!ready(player, WALL_ID)) return;
        walls.place(player);
        startCooldown(player, WALL_ID, "Gingerbread Wall", BossBar.Color.YELLOW, WALL_COOLDOWN_MS);
    }

    /**
     * Any shield cooldown (an axe hit, or an ability that breaks shields) on a player holding the Gingerbread Shield:
     * it lasts 20% longer and crumbs spill. The event also covers cooldowns other weapons set directly.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShieldDisabled(PlayerItemCooldownEvent event) {
        if (event.getType() != Material.SHIELD || event.getCooldown() <= 0) return;
        Player player = event.getPlayer();
        PlayerInventory inventory = player.getInventory();
        boolean main = weapon.isWeapon(inventory.getItemInMainHand()) && !limitDisabled(player, EquipmentSlot.HAND);
        boolean off = weapon.isWeapon(inventory.getItemInOffHand()) && !limitDisabled(player, EquipmentSlot.OFF_HAND);
        if (!main && !off) return;

        event.setCooldown((int) Math.ceil(event.getCooldown() * (1.0 + DISABLE_EXTRA)));
        crumbs.spill(player);
    }

    /** No sprinting on the crumbs. */
    @EventHandler(ignoreCancelled = true)
    public void onSprint(PlayerToggleSprintEvent event) {
        if (event.isSprinting() && crumbs.isCrumbed(event.getPlayer())) event.setCancelled(true);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        clearTaps(player);
        crumbs.removeOwned(player);
    }

    @Override
    protected void onPlayerDeath(Player player) {
        clearTaps(player);
    }

    @Override
    protected void onWeaponDropped(Player player) {
        clearTaps(player);
    }

    /** Ends everything this weapon has running: called when the plugin disables. */
    void shutdown() {
        for (Taps state : new ArrayList<>(taps.values())) {
            if (state.wait != null) state.wait.cancel();
        }
        taps.clear();
        crumbs.removeAll();
        walls.removeAll();
    }
}
