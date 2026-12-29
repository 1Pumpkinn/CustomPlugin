package net.rose.customplugin.listener;

import net.rose.customplugin.feature.team.TeamManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.IntConsumer;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponManager;
import net.rose.customplugin.api.registry.Customs;
import net.rose.customplugin.api.registry.WeaponRegistry;
import com.google.common.collect.Multimap;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Lore, attributes and the like are stored on the item when it is created, so weapons made before something changed
 * would keep the old version forever. This gives every existing copy the current one: lore, the unbreakable flag,
 * attribute modifiers (damage, attack speed), the resource pack model and the enchantments the weapon no longer gets.
 * Names and everything else stay as they are. Weapons that define an upgrade (see {@code CustomWeapon#upgrade}), like
 * the Turtle Shell armor, are also brought up to date once. The old Verdant armor is swapped for its Turtle Shell
 * piece.
 *
 * <p>It happens when a player joins, picks a weapon up or opens a chest, barrel, shulker box, ender chest or hopper,
 * and for everything online and loaded at once with {@link #refreshAll} (run by /customplugin reload). Weapons
 * inside shulker boxes are updated too. Tier, points and price are not stored on items: they are read from the config
 * every time, so they follow a config change on their own.
 */
public final class WeaponLoreRefresher implements Listener {

    /** The tag the Verdant armor had (a piece name: helmet, chestplate, leggings or boots). */
    private static final NamespacedKey LEGACY_VERDANT = NamespacedKey.fromString("customplugin:verdant_armor");

    private static final String OWN_PACKAGE = "net.rose.customplugin.";

    private static final Set<InventoryType> STORAGE = Set.of(InventoryType.CHEST, InventoryType.BARREL,
            InventoryType.SHULKER_BOX, InventoryType.ENDER_CHEST, InventoryType.HOPPER, InventoryType.DISPENSER,
            InventoryType.DROPPER);

    /** Time spent refreshing containers each tick, so a big server does not freeze on reload. */
    private static final long BUDGET_NANOS = 2_000_000;

    /** A chunk waiting for its containers to be refreshed. */
    private record Pending(World world, int x, int z) {
    }

    private final JavaPlugin plugin;
    private final WeaponRegistry registry;
    private final Customs customs;
    private final WeaponManager weapons;

    public WeaponLoreRefresher(JavaPlugin plugin, WeaponRegistry registry, Customs customs, WeaponManager weapons) {
        this.plugin = plugin;
        this.registry = registry;
        this.customs = customs;
        this.weapons = weapons;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        refreshInventory(event.getPlayer().getInventory());
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        Item item = event.getItem();
        ItemStack stack = item.getItemStack();
        ItemStack converted = fromVerdant(stack);
        if (converted != null) {
            item.setItemStack(converted);
        } else if (refresh(stack)) {
            item.setItemStack(stack);
        }
    }

    /** Chests, barrels, shulker boxes, ender chests and hoppers are brought up to date as they are opened. */
    @EventHandler(ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        Inventory inventory = event.getInventory();
        if (!STORAGE.contains(inventory.getType())) return;
        InventoryHolder holder = inventory.getHolder(false);
        if (holder != null && !(holder instanceof TeamManager.Vault) // vaults are storage, not menus
                && holder.getClass().getName().startsWith(OWN_PACKAGE)) return;
        refreshInventory(inventory);
    }

    /**
     * Brings every weapon the server can reach up to date: what online players carry (inventory, ender chest,
     * cursor) and dropped items right now, then the containers in loaded chunks a few at a time over the next ticks.
     * Offline players and unloaded chunks are covered when their owner joins or the container is opened.
     *
     * @param done told how many stacks were changed, once everything has been looked at
     */
    public void refreshAll(IntConsumer done) {
        int changed = 0;
        for (Player player : Bukkit.getOnlinePlayers()) {
            changed += refreshInventory(player.getInventory());
            changed += refreshInventory(player.getEnderChest());
            ItemStack cursor = player.getItemOnCursor();
            if (refresh(cursor)) {
                player.setItemOnCursor(cursor);
                changed++;
            }
        }
        Deque<Pending> chunks = new ArrayDeque<>();
        for (World world : Bukkit.getWorlds()) {
            for (Item item : world.getEntitiesByClass(Item.class)) {
                ItemStack stack = item.getItemStack();
                ItemStack converted = fromVerdant(stack);
                if (converted != null) {
                    item.setItemStack(converted);
                    changed++;
                } else if (refresh(stack)) {
                    item.setItemStack(stack);
                    changed++;
                }
            }
            for (Chunk chunk : world.getLoadedChunks()) chunks.add(new Pending(world, chunk.getX(), chunk.getZ()));
        }
        refreshChunks(chunks, changed, done);
    }

    private void refreshChunks(Deque<Pending> chunks, int alreadyChanged, IntConsumer done) {
        new BukkitRunnable() {
            private int changed = alreadyChanged;

            @Override
            public void run() {
                long stop = System.nanoTime() + BUDGET_NANOS;
                while (!chunks.isEmpty() && System.nanoTime() < stop) {
                    Pending next = chunks.poll();
                    // Unloaded since the reload: its containers are refreshed when opened.
                    if (!next.world().isChunkLoaded(next.x(), next.z())) continue;
                    for (BlockState state : next.world().getChunkAt(next.x(), next.z()).getTileEntities(false)) {
                        if (state instanceof Container container) changed += refreshInventory(container.getInventory());
                    }
                }
                if (chunks.isEmpty()) {
                    cancel();
                    done.accept(changed);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Brings every weapon in the inventory up to date. Returns how many stacks were changed. */
    public int refreshInventory(Inventory inventory) {
        int changed = 0;
        int size = inventory.getContents().length;
        for (int slot = 0; slot < size; slot++) {
            ItemStack stack = inventory.getItem(slot);
            ItemStack converted = fromVerdant(stack);
            if (converted != null) {
                inventory.setItem(slot, converted);
                changed++;
            } else if (refresh(stack)) {
                inventory.setItem(slot, stack);
                changed++;
            }
        }
        return changed;
    }

    /** A piece of the old Verdant armor becomes the matching Turtle Shell piece (null if the stack is not one). */
    private ItemStack fromVerdant(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasItemMeta() || LEGACY_VERDANT == null) return null;
        String piece = stack.getItemMeta().getPersistentDataContainer().get(LEGACY_VERDANT, PersistentDataType.STRING);
        return piece == null ? null : registry.create("turtle" + piece);
    }

    /** Brings one stack up to date, and what is inside it if it is a shulker box. True if anything changed. */
    public boolean refresh(ItemStack stack) {
        boolean changed = refreshWeapon(stack);
        if (refreshShulker(stack)) changed = true;
        return changed;
    }

    private boolean refreshShulker(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.getType().name().endsWith("SHULKER_BOX")) return false;
        if (!(stack.getItemMeta() instanceof BlockStateMeta meta) || !(meta.getBlockState() instanceof ShulkerBox box)) {
            return false;
        }
        if (refreshInventory(box.getInventory()) == 0) return false;
        meta.setBlockState(box);
        stack.setItemMeta(meta);
        return true;
    }

    private boolean refreshWeapon(ItemStack stack) {
        Customs.WeaponInfo weapon = customs.identify(stack);
        if (weapon == null) return false;

        ItemStack fresh = registry.create(weapon.id());
        if (fresh == null) return false;

        boolean changed = false;

        List<Component> lore = fresh.lore();
        if (!Objects.equals(stack.lore(), lore)) {
            stack.lore(lore);
            changed = true;
        }

        ItemMeta meta = stack.getItemMeta();
        ItemMeta freshMeta = fresh.getItemMeta();
        boolean metaChanged = false;
        // Armor with its own durability wears down; everything else never breaks.
        if (meta.isUnbreakable() != freshMeta.isUnbreakable()) {
            meta.setUnbreakable(freshMeta.isUnbreakable());
            metaChanged = true;
        }
        if (meta instanceof Damageable damageable && freshMeta instanceof Damageable freshDamageable
                && freshDamageable.hasMaxDamage()
                && (!damageable.hasMaxDamage() || damageable.getMaxDamage() != freshDamageable.getMaxDamage())) {
            damageable.setMaxDamage(freshDamageable.getMaxDamage());
            metaChanged = true;
        }

        if (!Objects.equals(meta.getItemModel(), freshMeta.getItemModel())) {
            meta.setItemModel(freshMeta.getItemModel());
            metaChanged = true;
        }

        Multimap<Attribute, AttributeModifier> freshModifiers = freshMeta.getAttributeModifiers();
        if (freshModifiers != null && !freshModifiers.isEmpty()
                && !Objects.equals(meta.getAttributeModifiers(), freshModifiers)) {
            meta.setAttributeModifiers(freshModifiers);
            metaChanged = true;
        }

        if (metaChanged) {
            stack.setItemMeta(meta);
            changed = true;
        }

        CustomWeapon definition = weapons.byId(weapon.id());
        if (definition != null && definition.stripSkippedEnchants(stack)) changed = true;
        if (definition != null && definition.upgrade(stack)) changed = true;
        return changed;
    }
}
