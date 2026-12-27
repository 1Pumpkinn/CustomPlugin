package net.rose.customplugin.feature.bounty;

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

/** The Bounty Board NPC: item display, name tag and an interaction entity for clicks. Spawn with /bountyboard spawn. */
public final class BountyBoardNpc implements Listener {

    private static final double REMOVE_RADIUS = 6;
    /** The model's height and width in blocks at scale 1 (23.5 and 20.2 pixels). */
    private static final double MODEL_HEIGHT = 25.5 / 16;
    private static final double MODEL_WIDTH = 20.2 / 16;

    private final JavaPlugin plugin;
    private final BountyMenu menu;
    private final NamespacedKey tag;
    private final ItemStack boardItem;

    public BountyBoardNpc(JavaPlugin plugin, BountyMenu menu) {
        this.plugin = plugin;
        this.menu = menu;
        this.tag = new NamespacedKey(plugin, "bounty_board");

        // resource pack model, base item is hidden
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(new NamespacedKey(plugin, "bounty_board"));
        stack.setItemMeta(meta);
        this.boardItem = stack;
    }

    /** Spawns the NPC at {@code feet} facing {@code yaw}. */
    public void spawn(Location feet, float yaw) {
        double scale = Math.max(0.1, plugin.getConfig().getDouble("bounty.npc.size", 1.85));
        // width stretch only
        double stretch = Math.max(0.1, plugin.getConfig().getDouble("bounty.npc.width-stretch", 1.15));
        double height = MODEL_HEIGHT * scale;
        double labelGap = plugin.getConfig().getDouble("bounty.npc.label-gap", 0.3);

        Location base = feet.clone();
        base.setYaw(Math.round(yaw / 45f) * 45f); // snap to 45 degrees
        base.setPitch(0);

        // model is centered on the entity, lift it half a block
        base.getWorld().spawn(base.clone().add(0, scale / 2, 0), ItemDisplay.class, display -> {
            display.setItemStack(boardItem.clone());
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            display.setBrightness(new Display.Brightness(15, 15));
            display.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                    new Vector3f((float) (scale * stretch), (float) scale, (float) scale), new Quaternionf()));
            display.setViewRange(1.5f);
            protect(display);
            display.setPersistent(true);
            display.getPersistentDataContainer().set(tag, PersistentDataType.BYTE, (byte) 1);
        });

        // click hitbox
        base.getWorld().spawn(base.clone(), Interaction.class, box -> {
            box.setInteractionWidth((float) (MODEL_WIDTH * scale * stretch));
            box.setInteractionHeight((float) height);
            box.setResponsive(true);
            protect(box);
            box.setPersistent(true);
            box.getPersistentDataContainer().set(tag, PersistentDataType.BYTE, (byte) 1);
        });

        String label = plugin.getConfig().getString("bounty.npc.label", "&6&lBounty Board");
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

    /** Invulnerable, no gravity. */
    private static void protect(Entity entity) {
        entity.setInvulnerable(true);
        entity.setGravity(false);
    }

    /** Removes NPC parts near {@code at}, returns how many. */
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
        // fires per hand, main hand only
        if (event.getHand() != EquipmentSlot.HAND) return;

        Player player = event.getPlayer();
        menu.open(player);
    }

    /** Cancel all damage to the NPC. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent event) {
        if (isNpcPart(event.getEntity())) event.setCancelled(true);
    }

    /** Player and projectile hits. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onHit(EntityDamageByEntityEvent event) {
        if (isNpcPart(event.getEntity())) event.setCancelled(true);
    }
}
