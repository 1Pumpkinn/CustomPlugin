package net.rose.customplugin.listener;

import net.rose.customplugin.feature.team.TeamManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.IntConsumer;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponManager;
import net.rose.customplugin.api.enchant.EnchantStorage;
import net.rose.customplugin.api.registry.Customs;
import net.rose.customplugin.api.registry.WeaponRegistry;
import com.google.common.collect.Multimap;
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

import java.util.Objects;
import java.util.Set;

/**
 * Updates existing weapons (lore, attributes, model, enchants, upgrades, old Verdant armor) on join, pickup,
 * container open and /customplugin reload.
 */
public final class WeaponLoreRefresher implements Listener {

    /** Old Verdant armor tag. */
    private static final NamespacedKey LEGACY_VERDANT = NamespacedKey.fromString("customplugin:verdant_armor");

    private static final String OWN_PACKAGE = "net.rose.customplugin.";

    private static final Set<InventoryType> STORAGE = Set.of(InventoryType.CHEST, InventoryType.BARREL,
            InventoryType.SHULKER_BOX, InventoryType.ENDER_CHEST, InventoryType.HOPPER, InventoryType.DISPENSER,
            InventoryType.DROPPER);

    /** Time budget per tick. */
    private static final long BUDGET_NANOS = 2_000_000;

    /** Chunk awaiting refresh. */
    private record Pending(World world, int x, int z) {
    }

    private final JavaPlugin plugin;
    private final WeaponRegistry registry;
    private final Customs customs;
    private final WeaponManager weapons;
    private final EnchantStorage enchants;

    public WeaponLoreRefresher(JavaPlugin plugin, WeaponRegistry registry, Customs customs, WeaponManager weapons,
                               EnchantStorage enchants) {
        this.plugin = plugin;
        this.registry = registry;
        this.customs = customs;
        this.weapons = weapons;
        this.enchants = enchants;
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

    /** Refresh on open. */
    @EventHandler(ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        Inventory inventory = event.getInventory();
        if (!STORAGE.contains(inventory.getType())) return;
        InventoryHolder holder = inventory.getHolder(false);
        if (holder != null && !(holder instanceof TeamManager.Vault) // vaults are storage
                && holder.getClass().getName().startsWith(OWN_PACKAGE)) return;
        refreshInventory(inventory);
    }

    /**
     * Refreshes online players and drops now, then loaded containers over several ticks.
     *
     * @param done receives the changed count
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
                    // unloaded: refreshed on open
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

    /** Returns the number changed. */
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

    /** Turtle Shell replacement, or null. */
    private ItemStack fromVerdant(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasItemMeta() || LEGACY_VERDANT == null) return null;
        String piece = stack.getItemMeta().getPersistentDataContainer().get(LEGACY_VERDANT, PersistentDataType.STRING);
        return piece == null ? null : registry.create("turtle" + piece);
    }

    /** Refreshes a stack (and shulker contents). True if changed. */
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

        // the weapon's current lore, keeping any forge enchants
        boolean changed = enchants.applyLore(stack, fresh.lore());

        ItemMeta meta = stack.getItemMeta();
        ItemMeta freshMeta = fresh.getItemMeta();
        boolean metaChanged = false;
        // only armor with durability wears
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
