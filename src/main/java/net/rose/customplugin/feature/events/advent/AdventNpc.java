package net.rose.customplugin.feature.events.advent;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * The gingerbread house NPC: the only way to open the advent calendar (/advent can't be typed, see
 * {@link net.rose.customplugin.feature.shop.ShopCommandGuard}). It is built from entities, so no NPC plugin is needed:
 * an item display wearing the {@code customplugin:ginger} model, a text label above it and an invisible interaction
 * entity as the click box. Right-clicking the box opens the {@link AdventMenu}.
 *
 * <p>Every part is tagged in its persistent data, so they save with the chunk (the NPC survives restarts) and
 * {@link #removeNear} can find them again. Place one with /adventnpc spawn.
 */
public final class AdventNpc implements Listener {

    private static final double REMOVE_RADIUS = 6;

    private final JavaPlugin plugin;
    private final AdventMenu menu;
    private final NamespacedKey tag;
    private final ItemStack gingerItem;

    public AdventNpc(JavaPlugin plugin, AdventMenu menu) {
        this.plugin = plugin;
        this.menu = menu;
        this.tag = new NamespacedKey(plugin, "advent_npc");

        // The ginger model from the resource pack (customplugin:item/ginger); the base item is never seen.
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(new NamespacedKey(plugin, "ginger"));
        stack.setItemMeta(meta);
        this.gingerItem = stack;
    }

    /** Places the NPC with its feet at {@code feet}, turned to look toward {@code yaw}. */
    public void spawn(Location feet, float yaw) {
        double scale = Math.max(0.1, plugin.getConfig().getDouble("advent.npc.scale", 3.5));
        // Extra stretch on the height only, so the house is taller without getting wider (1 = not stretched).
        double stretch = Math.max(0.1, plugin.getConfig().getDouble("advent.npc.height-scale", 0.82));
        double height = scale * stretch; // the model is one block tall at scale 1 (16 pixels)
        double labelGap = plugin.getConfig().getDouble("advent.npc.label-gap", 1.2);

        Location base = feet.clone();
        base.setYaw(yaw);
        base.setPitch(0);

        // Item displays centre the model on the entity, so lift it by half its height to stand on the ground.
        base.getWorld().spawn(base.clone().add(0, height / 2, 0), ItemDisplay.class, display -> {
            display.setItemStack(gingerItem.clone());
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            display.setBrightness(new Display.Brightness(15, 15));
            display.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                    new Vector3f((float) scale, (float) height, (float) scale), new Quaternionf()));
            display.setViewRange(1.5f);
            protect(display);
            display.setPersistent(true);
            display.getPersistentDataContainer().set(tag, PersistentDataType.BYTE, (byte) 1);
        });

        // The click box: a little wider than the model, as tall as it.
        base.getWorld().spawn(base.clone(), Interaction.class, box -> {
            box.setInteractionWidth((float) (scale * 1.4));
            box.setInteractionHeight((float) height);
            box.setResponsive(true);
            protect(box);
            box.setPersistent(true);
            box.getPersistentDataContainer().set(tag, PersistentDataType.BYTE, (byte) 1);
        });

        String label = plugin.getConfig().getString("advent.npc.label", "&c&lAdvent Calendar");
        if (label != null && !label.isBlank()) {
            Location above = base.clone().add(0, height + labelGap, 0);
            base.getWorld().spawn(above, TextDisplay.class, text -> {
                text.text(LegacyComponentSerializer.legacyAmpersand().deserialize(label));
                text.setBillboard(Display.Billboard.CENTER);
                text.setSeeThrough(false);
                protect(text);
                text.setPersistent(true);
                text.getPersistentDataContainer().set(tag, PersistentDataType.BYTE, (byte) 1);
            });
        }
    }

    /** Parts can't be hurt, pushed or fall: invulnerable and without gravity. */
    private static void protect(Entity entity) {
        entity.setInvulnerable(true);
        entity.setGravity(false);
    }

    /** Removes every NPC part within a few blocks of {@code at}; returns how many entities were removed. */
    public int removeNear(Location at) {
        List<Entity> found = new ArrayList<>();
        for (Entity entity : at.getWorld().getNearbyEntities(at, REMOVE_RADIUS, REMOVE_RADIUS, REMOVE_RADIUS)) {
            if (isNpcPart(entity)) found.add(entity);
        }
        found.forEach(Entity::remove);
        return found.size();
    }

    private boolean isNpcPart(Entity entity) {
        return entity.getPersistentDataContainer().has(tag, PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Interaction box) || !isNpcPart(box)) return;
        event.setCancelled(true);
        // The event fires once per hand; only the main hand opens it.
        if (event.getHand() != EquipmentSlot.HAND) return;

        Player player = event.getPlayer();
        menu.open(player);
    }

    /** The NPC can't be hurt or killed: every kind of damage is cancelled, whoever or whatever deals it. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent event) {
        if (isNpcPart(event.getEntity())) event.setCancelled(true);
    }

    /** Hits by a player or a projectile (the damage event above is cancelled too; this stops it earlier). */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onHit(EntityDamageByEntityEvent event) {
        if (isNpcPart(event.getEntity())) event.setCancelled(true);
    }
}
