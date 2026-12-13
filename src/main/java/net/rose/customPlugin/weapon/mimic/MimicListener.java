package net.rose.customPlugin.weapon.mimic;

import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.LastUsedWeapons;
import net.rose.customPlugin.api.OffhandRouter;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.cooldown.CooldownBars;
import net.rose.customPlugin.api.target.Targets;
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
 * Mimic Wand. F while looking at a player (or a mannequin, which copies the weapon it holds) turns the wand into a fresh copy of the weapon whose ability they primed or
 * used last and that they still carry, for {@value #FORM_MS} ms; then the very same wand comes back and the ability goes on
 * cooldown. While it is a copy, every ability and passive of that weapon works through the weapon's own listener,
 * because the item really is that weapon.
 *
 * <p>The copy never leaves its owner: it can't be dropped, put in a chest, an item frame or an armor stand, and if it
 * ends up anywhere else (death drops, a disc that comes home late) it turns back into the wand. It runs out by the
 * clock (stored on the item), so it also turns back after a relog, and every copy is turned back when the plugin
 * stops.
 */
public final class MimicListener extends AbilityListener<MimicWand> {

    private static final String COOLDOWN_ID = "mimic";
    /** How long the wand stays a copy. */
    private static final long FORM_MS = 60_000;
    /** Cooldown before the wand can copy again, counted from the moment it turns back. */
    private static final long COOLDOWN_MS = 60_000;
    private static final double RANGE = 40.0;
    private static final double RAY_SIZE = 0.5;
    private static final long SWEEP_TICKS = 5L;
    /** Last inventory slot that holds items: 0-35 storage, 36-39 armor, 40 offhand. */
    private static final int LAST_SLOT = 40;

    private final WeaponContext context;
    private final LastUsedWeapons lastUsed;
    private final OffhandRouter offhandRouter;
    private final BukkitTask sweepTask;
    /** One boss bar per player that carries a live copy, counting down to when it turns back. */
    private final Map<UUID, BossBar> formBars = new HashMap<>();
    /** The weapon each player is copying and the cooldowns of the real one, set aside until the copy turns back. */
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

    // ------------------------------------------------------------------ The ability

    /** F with the wand in hand (or in the offhand, when the weapon in the main hand could not use the key). */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (!ready(player, COOLDOWN_ID)) return; // the boss bar already shows the time left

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
        if (target instanceof Player targetPlayer) {
            used = lastUsed.lastUsedBy(targetPlayer);
            if (used == null || !carries(targetPlayer, used)) return;
        } else {
            // A mannequin has no ability history: it copies the weapon the mannequin is holding.
            used = heldBy(target);
            if (used == null) return;
        }

        ItemStack wand = inventory.getItem(slot);
        // The copy starts with clean cooldowns; the real weapon's are set aside and come back when the copy turns back.
        Set<String> ids = new HashSet<>(lastUsed.cooldownIdsOf(used));
        held.put(player.getUniqueId(), new Held(used, cooldowns.stash(player, ids)));
        ItemStack form = weapon.makeForm(used, player, wand, System.currentTimeMillis() + FORM_MS);
        inventory.setItem(slot, form);
        cooldowns.markActivity(player); // the F press was used, even though the form's bar is not a cooldown
        updateFormBar(player);

        Location at = player.getLocation().add(0, 1.0, 0);
        World world = player.getWorld();
        world.playSound(at, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, SoundCategory.PLAYERS, 1.0f, 1.2f);
        world.spawnParticle(Particle.PORTAL, at, 40, 0.4, 0.6, 0.4, 0.4);
    }

    /** The copyable weapon a mannequin holds in its main hand or offhand, or null. */
    private CustomWeapon heldBy(LivingEntity entity) {
        EntityEquipment equipment = entity.getEquipment();
        if (equipment == null) return null;
        for (ItemStack stack : new ItemStack[]{equipment.getItemInMainHand(), equipment.getItemInOffHand()}) {
            CustomWeapon found = context.weaponOf(stack);
            if (found != null && found.mimickable()) return found;
        }
        return null;
    }

    /** The first other player or mannequin along the crosshair (walls stop it; other mobs are ignored), or null. */
    private static LivingEntity lookedAtTarget(Player player) {
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection();
        World world = player.getWorld();
        RayTraceResult blocks = world.rayTraceBlocks(eye, direction, RANGE, FluidCollisionMode.NEVER, true);
        double reach = blocks == null ? RANGE : blocks.getHitPosition().distance(eye.toVector());
        RayTraceResult hit = world.rayTraceEntities(eye, direction, reach, RAY_SIZE,
                entity -> (entity instanceof Player || entity instanceof Mannequin) && Targets.isValidTarget(player, entity));
        return hit != null && hit.getHitEntity() instanceof LivingEntity target ? target : null;
    }

    /** Whether the player still has the weapon anywhere in their inventory (armor and offhand included). */
    private static boolean carries(Player player, CustomWeapon weapon) {
        for (ItemStack stack : player.getInventory().getContents()) {
            if (weapon.isWeapon(stack)) return true;
        }
        return false;
    }

    /**
     * Puts back the cooldowns the real weapon had before the copy was made. The copy's own cooldowns are NOT ended:
     * an ability used while mimicking keeps its own cooldown (30s for Hunter's Sight, say) instead of being swapped
     * for the Mimic Wand's.
     */
    private void restoreCooldowns(Player player) {
        Held was = held.remove(player.getUniqueId());
        if (was == null) return;
        cooldowns.restore(player, was.stash());
    }

    // ------------------------------------------------------------------ Turning back

    private void sweepAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            sweep(player, false, true);
            updateFormBar(player);
        }
    }

    @Override
    protected void onPlayerJoin(Player player) {
        sweep(player, false, true); // a copy that ran out while they were away turns back now
        updateFormBar(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        hideFormBar(player);
    }

    /**
     * Shows how long the player's copy has left (read from the time stored on the item, so it does not depend on the
     * cooldown system and also shows in creative and after a relog), or hides the bar if they carry none.
     */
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

    /** The live copy the player owns and carries (hotbar, inventory, armor, offhand or cursor), or null. */
    private ItemStack ownForm(Player player) {
        long now = System.currentTimeMillis();
        for (ItemStack stack : player.getInventory().getContents()) {
            if (weapon.isForm(stack) && !over(stack, player, now)) return stack;
        }
        ItemStack cursor = player.getItemOnCursor();
        return weapon.isForm(cursor) && !over(cursor, player, now) ? cursor : null;
    }

    /**
     * Turns back every copy the player carries that has run out (or, with {@code force}, every one of them), and any
     * copy that is not theirs. {@code cooldown} starts the wand's cooldown for their own copies; it is off while the
     * plugin shuts down.
     */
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

    /** Takes the copy away from the player's weapon systems and returns the wand to put in its place. */
    private ItemStack turnBack(Player player, ItemStack form, boolean cooldown) {
        ItemStack wand = weapon.wandOf(form);
        offhandRouter.weaponReleased(player, form); // whatever the copied weapon had armed is cancelled
        if (player.getUniqueId().equals(weapon.owner(form))) {
            hideFormBar(player);
            restoreCooldowns(player);
            if (cooldown) {
                startCooldown(player, COOLDOWN_ID, "Mimic", BossBar.Color.PURPLE, COOLDOWN_MS);
                player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE,
                        SoundCategory.PLAYERS, 0.8f, 0.7f);
            }
        }
        return wand;
    }

    /** Called when the plugin stops: every copy turns back, so none survives a restart. */
    public void shutdown() {
        sweepTask.cancel();
        for (Player player : Bukkit.getOnlinePlayers()) {
            sweep(player, true, false);
            hideFormBar(player);
        }
    }

    // ------------------------------------------------------------------ Keeping the copy with its owner

    /** The copy can't be dropped. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onFormDrop(PlayerDropItemEvent event) {
        if (!weapon.isForm(event.getItemDrop().getItemStack())) return;
        event.setCancelled(true);
    }

    /** Dying with a copy drops the wand, not the copy. (With keepInventory it stays and runs out as usual.) */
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

    /** A copy lying around (a disc that could not come home, say) is picked up as the wand, unless it is the owner's own live one. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onFormPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        Item item = event.getItem();
        ItemStack stack = item.getItemStack();
        if (!weapon.isForm(stack)) return;
        if (!over(stack, player, System.currentTimeMillis())) return;
        item.setItemStack(weapon.wandOf(stack));
    }

    /** The copy can't go into a chest, ender chest, anvil or any other container. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onFormClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!foreign(top)) return;
        Inventory clicked = event.getClickedInventory();
        boolean intoTop = clicked != null && clicked.equals(top);

        boolean moves = false;
        if (intoTop && weapon.isForm(event.getCursor())) moves = true; // placed from the cursor
        if (!intoTop && event.getClick().isShiftClick() && weapon.isForm(event.getCurrentItem())) moves = true; // shift-clicked in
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

    /** The player's own inventory screen (its crafting grid) is fine; any real container is not. */
    private static boolean foreign(Inventory top) {
        return top.getType() != InventoryType.CRAFTING && top.getType() != InventoryType.PLAYER;
    }
}
