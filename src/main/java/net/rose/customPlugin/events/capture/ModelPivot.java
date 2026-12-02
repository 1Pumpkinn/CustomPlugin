package net.rose.customPlugin.events.capture;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.NamespacedKey;
import org.bukkit.plugin.java.JavaPlugin;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Finds the visual center of a weapon's model, as an item display in the {@code fixed} context draws it.
 *
 * <p>Most weapon models are built far from the middle of their 16x16x16 cube (a sword that is 30 units tall, a
 * display transform that shifts it sideways...). An item display turns around its own origin, so such a model
 * swings around it in an orbit. The spin moves the display by the opposite of this center, so the model turns on
 * its own axis. The models come from the plugin's bundled resource pack (customplugin/assets/...). Anything that
 * can't be read (a flat item, a missing file, a model with no elements) gives 0, 0, 0: those are centered already.
 */
final class ModelPivot {

    private static final int MAX_PARENTS = 5;

    private ModelPivot() {
    }

    /**
     * The center of the model, in blocks, in the display's space (after the model's own fixed transform), for an
     * item whose model is {@code modelKey} ({@code customplugin:<name>}).
     */
    static Vector3f find(JavaPlugin plugin, NamespacedKey modelKey) {
        Vector3f none = new Vector3f();
        if (modelKey == null) return none;
        try {
            JsonObject items = read(plugin, "customplugin/assets/" + modelKey.getNamespace() + "/items/" + modelKey.getKey() + ".json");
            if (items == null) return none;
            String model = modelOf(items);
            if (model == null) return none;

            JsonObject elementsOwner = null;
            JsonObject fixed = null;
            String next = model;
            for (int depth = 0; depth < MAX_PARENTS && next != null; depth++) {
                JsonObject json = readModel(plugin, next);
                if (json == null) break;
                if (elementsOwner == null && json.has("elements")) elementsOwner = json;
                if (fixed == null && json.has("display") && json.getAsJsonObject("display").has("fixed")) {
                    fixed = json.getAsJsonObject("display").getAsJsonObject("fixed");
                }
                next = json.has("parent") ? json.get("parent").getAsString() : null;
            }
            if (elementsOwner == null) return none;

            // The middle of the box around every element, in blocks (the elements are in sixteenths).
            float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
            float[] max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            JsonArray elements = elementsOwner.getAsJsonArray("elements");
            for (JsonElement element : elements) {
                JsonArray from = element.getAsJsonObject().getAsJsonArray("from");
                JsonArray to = element.getAsJsonObject().getAsJsonArray("to");
                for (int i = 0; i < 3; i++) {
                    min[i] = Math.min(min[i], Math.min(from.get(i).getAsFloat(), to.get(i).getAsFloat()));
                    max[i] = Math.max(max[i], Math.max(from.get(i).getAsFloat(), to.get(i).getAsFloat()));
                }
            }
            Vector3f center = new Vector3f((min[0] + max[0]) / 32f, (min[1] + max[1]) / 32f, (min[2] + max[2]) / 32f);

            // What the game does for the fixed context: translate, rotate, scale, then move the model's middle to 0.
            Vector3f translation = vector(fixed, "translation", 0f).div(16f);
            Vector3f rotation = vector(fixed, "rotation", 0f);
            Vector3f scale = vector(fixed, "scale", 1f);
            Quaternionf turn = new Quaternionf().rotationXYZ((float) Math.toRadians(rotation.x),
                    (float) Math.toRadians(rotation.y), (float) Math.toRadians(rotation.z));
            return center.sub(0.5f, 0.5f, 0.5f).mul(scale).rotate(turn).add(translation);
        } catch (RuntimeException e) {
            return none; // a model this can't make sense of is simply not corrected
        }
    }

    private static Vector3f vector(JsonObject owner, String name, float fallback) {
        if (owner == null || !owner.has(name)) return new Vector3f(fallback, fallback, fallback);
        JsonArray array = owner.getAsJsonArray(name);
        return new Vector3f(array.get(0).getAsFloat(), array.get(1).getAsFloat(), array.get(2).getAsFloat());
    }

    /** The first {@code minecraft:model} an items definition points to (bows and the like have several). */
    private static String modelOf(JsonElement node) {
        if (node.isJsonObject()) {
            JsonObject object = node.getAsJsonObject();
            if (object.has("type") && object.has("model") && object.get("model").isJsonPrimitive()
                    && "minecraft:model".equals(object.get("type").getAsString())) {
                return object.get("model").getAsString();
            }
            for (String key : object.keySet()) {
                String found = modelOf(object.get(key));
                if (found != null) return found;
            }
        } else if (node.isJsonArray()) {
            for (JsonElement child : node.getAsJsonArray()) {
                String found = modelOf(child);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** {@code customplugin:item/name}; models of other namespaces (vanilla parents) are not in the plugin. */
    private static JsonObject readModel(JavaPlugin plugin, String id) {
        int colon = id.indexOf(':');
        String namespace = colon < 0 ? "minecraft" : id.substring(0, colon);
        String path = colon < 0 ? id : id.substring(colon + 1);
        if (!namespace.equals("customplugin")) return null;
        return read(plugin, "customplugin/assets/" + namespace + "/models/" + path + ".json");
    }

    private static JsonObject read(JavaPlugin plugin, String resource) {
        try (InputStream stream = plugin.getResource(resource)) {
            if (stream == null) return null;
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return null;
        }
    }
}
