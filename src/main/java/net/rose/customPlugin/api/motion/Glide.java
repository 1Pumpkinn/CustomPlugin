package net.rose.customPlugin.api.motion;

import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;

import java.util.List;

/**
 * Smooth forced movement. Calling setVelocity every tick overwrites what the client is simulating with something a
 * ping out of date, which rubber bands. Instead the client's own physics is changed for a moment (no gravity, and for
 * a dash no drag either) and the velocity is sent once.
 *
 * <p>Every start must be matched by a {@link #stop}. The modifiers are transient, so they are never saved with the
 * player. {@code id} keeps features apart: stopping one does not end another that is still running.
 */
public final class Glide {

    private static final String PREFIX = "glide_";
    private static final List<Attribute> ATTRIBUTES = List.of(Attribute.GRAVITY, Attribute.AIR_DRAG_MODIFIER,
            Attribute.FRICTION_MODIFIER, Attribute.JUMP_STRENGTH, Attribute.KNOCKBACK_RESISTANCE);

    private Glide() {
    }

    /** Holds the player still in the air. Drag stays, so their own movement keys barely move them. */
    public static void hover(Plugin plugin, Player player, String id) {
        stop(plugin, player, id);
        NamespacedKey key = key(plugin, id);
        zero(player, Attribute.GRAVITY, key);
        zero(player, Attribute.JUMP_STRENGTH, key); // jumping without gravity would fly upwards
        player.setVelocity(new Vector());
    }

    /** Sends the player in a straight line at this velocity (blocks per tick) until stopped. */
    public static void launch(Plugin plugin, Player player, String id, Vector velocity) {
        stop(plugin, player, id);
        NamespacedKey key = key(plugin, id);
        zero(player, Attribute.GRAVITY, key);
        zero(player, Attribute.JUMP_STRENGTH, key);
        zero(player, Attribute.AIR_DRAG_MODIFIER, key);
        zero(player, Attribute.FRICTION_MODIFIER, key);
        // Without the per-tick override, a hit would knock the dash off course.
        add(player, Attribute.KNOCKBACK_RESISTANCE, key, 1.0, AttributeModifier.Operation.ADD_NUMBER);
        player.setVelocity(velocity);
    }

    /** Gives normal physics back. Momentum is kept and slows down naturally. Safe to call when not gliding. */
    public static void stop(Plugin plugin, Player player, String id) {
        NamespacedKey key = key(plugin, id);
        for (Attribute attribute : ATTRIBUTES) {
            AttributeInstance instance = player.getAttribute(attribute);
            if (instance != null) instance.removeModifier(key);
        }
    }

    /** For plugin disable, when the tasks that would have called {@link #stop} never run. */
    public static void stopAll(Plugin plugin) {
        String namespace = key(plugin, "").getNamespace();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            for (Attribute attribute : ATTRIBUTES) {
                AttributeInstance instance = player.getAttribute(attribute);
                if (instance == null) continue;
                for (AttributeModifier modifier : List.copyOf(instance.getModifiers())) {
                    NamespacedKey key = modifier.getKey();
                    if (key.getNamespace().equals(namespace) && key.getKey().startsWith(PREFIX)) {
                        instance.removeModifier(modifier);
                    }
                }
            }
        }
    }

    private static NamespacedKey key(Plugin plugin, String id) {
        return new NamespacedKey(plugin, PREFIX + id);
    }

    private static void zero(Player player, Attribute attribute, NamespacedKey key) {
        add(player, attribute, key, -1.0, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
    }

    private static void add(Player player, Attribute attribute, NamespacedKey key, double amount,
                            AttributeModifier.Operation operation) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) {
            instance.addTransientModifier(new AttributeModifier(key, amount, operation, EquipmentSlotGroup.ANY));
        }
    }
}
