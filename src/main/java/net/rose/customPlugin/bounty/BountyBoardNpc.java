package net.rose.customPlugin.bounty;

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
 * The Bounty Board in the world: an item display wearing the {@code customplugin:bounty_board} model, a name above it
 * and an invisible interaction entity as the click box. Right-clicking it opens the {@link BountyMenu}. All parts are
 * tagged and saved with the chunk, so the board survives restarts. Place one with /bountyboard spawn.
 */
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

        // The board model from the resource pack (customplugin:item/bounty_board); the base item is never seen.
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(new NamespacedKey(plugin, "bounty_board"));
        stack.setItemMeta(meta);
        this.boardItem = stack;
    }

    /** Places the NPC with its feet at {@code feet}, turned to look toward {@code yaw}. */
    public void spawn(Location feet, float yaw) {
        double scale = Math.max(0.1, plugin.getConfig().getDouble("bounty.npc.size", 1.85));
        // Extra stretch from side to side only, so the board is wider without getting taller (1 = not stretched).
        double stretch = Math.max(0.1, plugin.getConfig().getDouble("bounty.npc.width-stretch", 1.15));
        double height = MODEL_HEIGHT * scale;
        double labelGap = plugin.getConfig().getDouble("bounty.npc.label-gap", 0.3);

        Location base = feet.clone();
        base.setYaw(Math.round(yaw / 45f) * 45f); // squared up, so the board is not slightly crooked
        base.setPitch(0);

        // The model's 16x16x16 space is centred on the entity, so half a block (scaled) up puts its feet on the ground.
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

        // The click box: as wide and as tall as the model.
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
