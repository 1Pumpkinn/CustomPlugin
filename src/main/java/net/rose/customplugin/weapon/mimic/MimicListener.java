package net.rose.customplugin.weapon.mimic;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.LastUsedWeapons;
import net.rose.customplugin.api.OffhandRouter;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.api.cooldown.CooldownBars;
import net.rose.customplugin.api.target.Targets;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.ListIterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * F on a player turns the wand into a copy of the weapon they last used (sneak or mannequin: the held one) for
 * {@value #FORM_MS} ms, then it reverts and goes on cooldown.
 *
 * <p>Copies can't be dropped or stored, and revert if they end up elsewhere, expire or the plugin stops.
 */
public final class MimicListener extends AbilityListener<MimicWand> {

    private static final String COOLDOWN_ID = "mimic";
    /** Copy duration. */
    private static final long FORM_MS = 60_000;
    /** Cooldown after reverting. */
    private static final long COOLDOWN_MS = 60_000;
    private static final double RANGE = 40.0;
    private static final double RAY_SIZE = 0.5;
    private static final long SWEEP_TICKS = 5L;
    /** 0-35 storage, 36-39 armor, 40 offhand. */
    private static final int LAST_SLOT = 40;

    private final WeaponContext context;
    private final LastUsedWeapons lastUsed;
    private final OffhandRouter offhandRouter;
    private final BukkitTask sweepTask;
    /** Countdown bar per player with a copy. */
    private final Map<UUID, BossBar> formBars = new HashMap<>();
    /** Copied weapon and saved cooldowns per player. */
    private final Map<UUID, Held> held = new HashMap<>();

    private record Held(CustomWeapon weapon, CooldownBars.Stash stash) {
    }

    public MimicListener(WeaponContext context, MimicWand weapon) {
        super(context, weapon);
        this.context = context;
        this.lastUsed = context.lastUsed();
        this.offhandRouter = context.offhand();
        this.sweepTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::sweepAll, SWEEP_TICKS, SWEEP_TICKS);
    }

    @Override
    protected boolean hasSneakAbility() {
        return true;
    }

    /** F copies the last used weapon, sneak + F the held one. Also works from the offhand. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (onCooldown(player, COOLDOWN_ID)) return; // boss bar shows time left

        PlayerInventory inventory = player.getInventory();
        int slot;
        if (weapon.isWeapon(inventory.getItemInMainHand())) {
            slot = inventory.getHeldItemSlot();
        } else if (weapon.isWeapon(inventory.getItemInOffHand())) {
            slot = LAST_SLOT;
        } else {
            return;
        }

        LivingEntity target = lookedAtTarget(player);
        if (target == null) return;
        CustomWeapon used;
        if (!sneaking && target instanceof Player targetPlayer) {
            used = lastUsed.lastUsedBy(targetPlayer);
            if (used == null || !carries(targetPlayer, used)) return;
        } else {
            // mannequins have no history, so copy held
            used = heldBy(target);
            if (used == null) return;
        }

        ItemStack wand = inventory.getItem(slot);
        // fresh cooldowns for the copy; real ones restored later
        Set<String> ids = new HashSet<>(lastUsed.cooldownIdsOf(used));
        held.put(player.getUniqueId(), new Held(used, cooldowns.stash(player, ids)));
        ItemStack form = weapon.makeForm(used, player, wand, System.currentTimeMillis() + FORM_MS);
        inventory.setItem(slot, form);
        cooldowns.recordUse(player); // count the F press
        updateFormBar(player);

        Location at = player.getLocation().add(0, 1.0, 0);
        World world = player.getWorld();
        world.playSound(at, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, SoundCategory.PLAYERS, 1.0f, 1.2f);
        world.spawnParticle(Particle.PORTAL, at, 40, 0.4, 0.6, 0.4, 0.4);
    }

    /** Copyable weapon in either hand, or null. */
    private CustomWeapon heldBy(LivingEntity entity) {
        EntityEquipment equipment = entity.getEquipment();
        if (equipment == null) return null;
        for (ItemStack stack : new ItemStack[]{equipment.getItemInMainHand(), equipment.getItemInOffHand()}) {
            CustomWeapon found = context.weaponOf(stack);
            if (found != null && found.mimickable()) return found;
        }
        return null;
    }

    /** First player or mannequin on the crosshair, or null. */
    private static LivingEntity lookedAtTarget(Player player) {
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection();
        World world = player.getWorld();
        RayTraceResult blocks = world.rayTraceBlocks(eye, direction, RANGE, FluidCollisionMode.NEVER, true);
        double reach = blocks == null ? RANGE : blocks.getHitPosition().distance(eye.toVector());
        RayTraceResult hit = world.rayTraceEntities(eye, direction, reach, RAY_SIZE,
                entity -> (entity instanceof Player || entity instanceof Mannequin) && Targets.canTarget(player, entity));
        return hit != null && hit.getHitEntity() instanceof LivingEntity target ? target : null;
    }

    /** Whether the player still has the weapon. */
    private static boolean carries(Player player, CustomWeapon weapon) {
        for (ItemStack stack : player.getInventory().getContents()) {
            if (weapon.isWeapon(stack)) return true;
        }
        return false;
    }

    /** Restores the real weapon's saved cooldowns. The copy's cooldowns keep running. */
    private void restoreCooldowns(Player player) {
        Held was = held.remove(player.getUniqueId());
        if (was == null) return;
        cooldowns.restore(player, was.stash());
    }

    private void sweepAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            sweep(player, false, true);
            updateFormBar(player);
        }
    }

    @Override
    protected void onPlayerJoin(Player player) {
        sweep(player, false, true); // revert copies that expired while offline
        updateFormBar(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        hideFormBar(player);
    }

    /** Updates the countdown bar from the item's expiry time. */
    private void updateFormBar(Player player) {
        ItemStack form = ownForm(player);
        if (form == null) {
            hideFormBar(player);
            return;
        }

        long left = Math.max(0L, weapon.until(form) - System.currentTimeMillis());
        long seconds = (left + 999) / 1000;
        Component title = Component.text("Mimic: " + PlainTextComponentSerializer.plainText().serialize(form.effectiveName())
                + " - " + seconds + "s", NamedTextColor.WHITE);
        float progress = Math.max(0f, Math.min(1f, (float) left / FORM_MS));

        BossBar bar = formBars.get(player.getUniqueId());
        if (bar == null) {
            bar = BossBar.bossBar(title, progress, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
            formBars.put(player.getUniqueId(), bar);
            player.showBossBar(bar);
        } else {
            bar.name(title);
            bar.progress(progress);
        }
    }

    private void hideFormBar(Player player) {
        BossBar bar = formBars.remove(player.getUniqueId());
        if (bar != null) player.hideBossBar(bar);
    }

    /** The player's own live copy, or null. */
    private ItemStack ownForm(Player player) {
        long now = System.currentTimeMillis();
        for (ItemStack stack : player.getInventory().getContents()) {
            if (weapon.isForm(stack) && !over(stack, player, now)) return stack;
        }
        ItemStack cursor = player.getItemOnCursor();
        return weapon.isForm(cursor) && !over(cursor, player, now) ? cursor : null;
    }

    /** Reverts expired (or all, with {@code force}) and foreign copies. {@code cooldown} is off during shutdown. */
    private void sweep(Player player, boolean force, boolean cooldown) {
        PlayerInventory inventory = player.getInventory();
        long now = System.currentTimeMillis();
        for (int slot = 0; slot <= LAST_SLOT; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!weapon.isForm(stack) || !(force || over(stack, player, now))) continue;
            inventory.setItem(slot, turnBack(player, stack, cooldown));
        }
        ItemStack cursor = player.getItemOnCursor();
        if (weapon.isForm(cursor) && (force || over(cursor, player, now))) {
            player.setItemOnCursor(turnBack(player, cursor, cooldown));
        }
    }

    private boolean over(ItemStack form, Player holder, long now) {
        return weapon.until(form) <= now || !holder.getUniqueId().equals(weapon.owner(form));
    }

    /** Cleans up the copy and returns the wand. */
    private ItemStack turnBack(Player player, ItemStack form, boolean cooldown) {
        ItemStack wand = weapon.wandOf(form);
        offhandRouter.weaponReleased(player, form); // cancel anything the copy armed
        if (player.getUniqueId().equals(weapon.owner(form))) {
            hideFormBar(player);
            restoreCooldowns(player);
            if (cooldown) {
                startCooldown(player, COOLDOWN_ID, "Mimic", COOLDOWN_MS);
                player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE,
                        SoundCategory.PLAYERS, 0.8f, 0.7f);
            }
        }
        return wand;
    }

    /** Reverts all copies on shutdown. */
    public void shutdown() {
        sweepTask.cancel();
        for (Player player : Bukkit.getOnlinePlayers()) {
            sweep(player, true, false);
            hideFormBar(player);
        }
    }

    /** No dropping copies. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onFormDrop(PlayerDropItemEvent event) {
        if (!weapon.isForm(event.getItemDrop().getItemStack())) return;
        event.setCancelled(true);
    }

    /** Death drops the wand, not the copy. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onFormDeath(PlayerDeathEvent event) {
        if (event.getKeepInventory()) return;
        hideFormBar(event.getEntity());
        restoreCooldowns(event.getEntity());
        ListIterator<ItemStack> drops = event.getDrops().listIterator();
        while (drops.hasNext()) {
            ItemStack drop = drops.next();
            if (weapon.isForm(drop)) drops.set(weapon.wandOf(drop));
        }
    }

    /** Loose copies are picked up as the wand, unless it's your own live one. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onFormPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        Item item = event.getItem();
        ItemStack stack = item.getItemStack();
        if (!weapon.isForm(stack)) return;
        if (!over(stack, player, System.currentTimeMillis())) return;
        item.setItemStack(weapon.wandOf(stack));
    }

    /** No putting copies in containers. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onFormClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!foreign(top)) return;
        Inventory clicked = event.getClickedInventory();
        boolean intoTop = clicked != null && clicked.equals(top);

        boolean moves = false;
        if (intoTop && weapon.isForm(event.getCursor())) moves = true; // from cursor
        if (!intoTop && event.getClick().isShiftClick() && weapon.isForm(event.getCurrentItem())) moves = true; // shift-click
        if (intoTop && event.getClick() == ClickType.NUMBER_KEY && event.getWhoClicked() instanceof Player player) {
            int button = event.getHotbarButton();
            if (button >= 0 && weapon.isForm(player.getInventory().getItem(button))) moves = true;
        }
        if (intoTop && event.getClick() == ClickType.SWAP_OFFHAND && event.getWhoClicked() instanceof Player player) {
            if (weapon.isForm(player.getInventory().getItemInOffHand())) moves = true;
        }
        if (!moves) return;

        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onFormDrag(InventoryDragEvent event) {
        if (!weapon.isForm(event.getOldCursor())) return;
        Inventory top = event.getView().getTopInventory();
        if (!foreign(top)) return;
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < top.getSize()) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onFormFrame(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof ItemFrame)) return;
        PlayerInventory inventory = event.getPlayer().getInventory();
        ItemStack held = event.getHand() == EquipmentSlot.OFF_HAND ? inventory.getItemInOffHand() : inventory.getItemInMainHand();
        if (weapon.isForm(held)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onFormStand(PlayerArmorStandManipulateEvent event) {
        if (weapon.isForm(event.getPlayerItem())) event.setCancelled(true);
    }

    /** Own inventory is fine, containers aren't. */
    private static boolean foreign(Inventory top) {
        return top.getType() != InventoryType.CRAFTING && top.getType() != InventoryType.PLAYER;
    }
}
