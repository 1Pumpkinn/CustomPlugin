package net.rose.customplugin.api.motion;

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
 * Smooth forced movement. Instead of setting velocity every tick (which rubber bands), changes client physics
 * briefly and sends velocity once.
 *
 * <p>Pair every start with {@link #stop}; {@code id} keeps features separate. Modifiers aren't saved.
 */
public final class Glide {

    private static final String PREFIX = "glide_";
    private static final List<Attribute> ATTRIBUTES = List.of(Attribute.GRAVITY, Attribute.AIR_DRAG_MODIFIER,
            Attribute.FRICTION_MODIFIER, Attribute.JUMP_STRENGTH, Attribute.KNOCKBACK_RESISTANCE);

    /** Change needed before resending velocity. */
    private static final double DRIFT_SQUARED = 0.3 * 0.3;

    private Glide() {
    }

    /** Holds the player in the air. */
    public static void hover(Plugin plugin, Player player, String id) {
        stop(plugin, player, id);
        NamespacedKey key = key(plugin, id);
        zero(player, Attribute.GRAVITY, key);
        zero(player, Attribute.JUMP_STRENGTH, key); // jumping would fly
        player.setVelocity(new Vector());
    }

    /** Straight-line movement until stopped. */
    public static void launch(Plugin plugin, Player player, String id, Vector velocity) {
        stop(plugin, player, id);
        NamespacedKey key = key(plugin, id);
        zero(player, Attribute.GRAVITY, key);
        zero(player, Attribute.JUMP_STRENGTH, key);
        zero(player, Attribute.AIR_DRAG_MODIFIER, key);
        zero(player, Attribute.FRICTION_MODIFIER, key);
        // so hits don't knock it off course
        add(player, Attribute.KNOCKBACK_RESISTANCE, key, 1.0, AttributeModifier.Operation.ADD_NUMBER);
        player.setVelocity(velocity);
    }

    /** Ground friction during a launch, to stop sliding. */
    public static void restoreFriction(Plugin plugin, Player player, String id) {
        AttributeInstance instance = player.getAttribute(Attribute.FRICTION_MODIFIER);
        if (instance != null) instance.removeModifier(key(plugin, id));
    }

    /** After {@link #launch}: tiny gravity so friction applies on landing. */
    public static void keepGrounded(Plugin plugin, Player player, String id) {
        NamespacedKey key = key(plugin, id);
        AttributeInstance gravity = player.getAttribute(Attribute.GRAVITY);
        if (gravity != null) gravity.removeModifier(key);
        add(player, Attribute.GRAVITY, key, -0.95, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
    }

    /** Double friction to stop on landing. No effect mid-air. */
    public static void stickyGround(Plugin plugin, Player player, String id) {
        stop(plugin, player, id);
        add(player, Attribute.FRICTION_MODIFIER, key(plugin, id), 1.0, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
    }

    /** For re-aiming pulls: only resends on change. Pass the result back next tick. */
    public static Vector steer(Plugin plugin, Player player, String id, Vector sent, Vector wanted) {
        if (sent == null) launch(plugin, player, id, wanted);
        else if (sent.distanceSquared(wanted) > DRIFT_SQUARED) player.setVelocity(wanted);
        else return sent;
        return wanted.clone();
    }

    /**
     * Like {@link #steer}, but resends every tick, so speed lost to ground friction or a clipped edge comes back.
     */
    public static Vector drive(Plugin plugin, Player player, String id, Vector sent, Vector wanted) {
        if (sent == null) launch(plugin, player, id, wanted);
        else player.setVelocity(wanted);
        return wanted.clone();
    }

    /** Removes ground friction only, so periodic velocity carries evenly. */
    public static void grip(Plugin plugin, Player player, String id) {
        stop(plugin, player, id);
        zero(player, Attribute.FRICTION_MODIFIER, key(plugin, id));
    }

    /** Restores physics. Safe if not gliding. */
    public static void stop(Plugin plugin, Player player, String id) {
        NamespacedKey key = key(plugin, id);
        for (Attribute attribute : ATTRIBUTES) {
            AttributeInstance instance = player.getAttribute(attribute);
            if (instance != null) instance.removeModifier(key);
        }
    }

    /** Cleanup on disable. */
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
