package net.rose.customplugin.feature.events.capture;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.plugin.java.JavaPlugin;
import org.joml.Vector3f;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Works out how a weapon should be shown floating above a capture point: which display context to draw it in, how big
 * it is and where its visual center is, so it turns on its own axis.
 *
 * <p>Weapon models fall in two groups:
 * <ul>
 *   <li><b>Flat</b> items (an icon, no {@code elements}: the trident's icon, bows, discs...). They look right in the
 *       {@code fixed} context with the default scale, so they are left alone.</li>
 *   <li><b>3D</b> items (Blockbench models with {@code elements}: shield, scythe, mace...). Their {@code display}
 *       transforms are made for being held in a hand (the shield is shifted and shrunk for the off hand, swords are
 *       tilted), so in the {@code fixed} context they came out off center, tilted or tiny. They are drawn with the
 *       {@code none} context instead, which applies no display transform at all: the model as it was built, upright,
 *       scaled to a common size and centered from its own geometry.</li>
 * </ul>
 * The models come from the plugin's bundled resource pack (customplugin/assets/...). Anything that can't be read (a
 * missing file, an odd item definition) gives the flat fit, which is the old behaviour.
 */
final class ModelPivot {

    private static final int MAX_PARENTS = 6;
    /** A 3D model is scaled so that its longest side is this many blocks, whatever size it was built at. */
    private static final float TARGET_BLOCKS = 1.5f;
    private static final float MIN_SCALE = 0.5f;
    private static final float MAX_SCALE = 4f;

    private ModelPivot() {
    }

    /**
     * How to draw one prize.
     *
     * @param context the item display context to use
     * @param pivot   the model's visual center in blocks (before scaling), 0, 0, 0 when it is centered already
     * @param scale   the uniform scale to draw it at
     */
    record Fit(ItemDisplay.ItemDisplayTransform context, Vector3f pivot, float scale) {
    }

    /** The fit for an item whose model is {@code modelKey} ({@code customplugin:<name>}). */
    static Fit fit(JavaPlugin plugin, NamespacedKey modelKey, float flatScale) {
        Fit flat = new Fit(ItemDisplay.ItemDisplayTransform.FIXED, new Vector3f(), flatScale);
        if (modelKey == null) return flat;
        try {
            JsonObject definition = read(plugin, "customplugin/assets/" + modelKey.getNamespace() + "/items/" + modelKey.getKey() + ".json");
            if (definition == null || !definition.has("model")) return flat;
            String model = resolve(definition.get("model"));
            if (model == null) return flat;

            // Walk up the parents to the first model that has elements of its own.
            JsonObject owner = null;
            String next = model;
            for (int depth = 0; depth < MAX_PARENTS && next != null; depth++) {
                JsonObject json = readModel(plugin, next);
                if (json == null) break;
                if (json.has("elements") && !json.getAsJsonArray("elements").isEmpty()) {
                    owner = json;
                    break;
                }
                next = json.has("parent") ? json.get("parent").getAsString() : null;
            }
            if (owner == null) return flat; // flat item: fine in the fixed context

            // The box around every element, in sixteenths.
            float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
            float[] max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            for (JsonElement element : owner.getAsJsonArray("elements")) {
                JsonArray from = element.getAsJsonObject().getAsJsonArray("from");
                JsonArray to = element.getAsJsonObject().getAsJsonArray("to");
                for (int i = 0; i < 3; i++) {
                    min[i] = Math.min(min[i], Math.min(from.get(i).getAsFloat(), to.get(i).getAsFloat()));
                    max[i] = Math.max(max[i], Math.max(from.get(i).getAsFloat(), to.get(i).getAsFloat()));
                }
            }
            float longest = Math.max(max[0] - min[0], Math.max(max[1] - min[1], max[2] - min[2])) / 16f;
            if (longest <= 0f) return flat;

            // Model space is a 16-unit cube whose middle is drawn at the display's origin.
            Vector3f center = new Vector3f((min[0] + max[0]) / 32f - 0.5f, (min[1] + max[1]) / 32f - 0.5f,
                    (min[2] + max[2]) / 32f - 0.5f);
            float scale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, TARGET_BLOCKS / longest));
            return new Fit(ItemDisplay.ItemDisplayTransform.NONE, center, scale);
        } catch (RuntimeException e) {
            return flat; // a model this can't make sense of is simply not corrected
        }
    }

    /**
     * The model an item shows in the {@code fixed} context while idle (not in use, not drawn, not cast), following
     * the item definition the way the game does: a {@code display_context} select picks its fixed case or its
     * fallback, a condition takes its {@code on_false}, a range dispatch its fallback.
     */
    private static String resolve(JsonElement node) {
        if (node == null || !node.isJsonObject()) return null;
        JsonObject object = node.getAsJsonObject();
        String type = object.has("type") ? object.get("type").getAsString() : "";
        switch (type) {
            case "minecraft:model":
                return object.has("model") && object.get("model").isJsonPrimitive() ? object.get("model").getAsString() : null;
            case "minecraft:condition":
                return resolve(object.get("on_false"));
            case "minecraft:select": {
                boolean contextSelect = object.has("property")
                        && "minecraft:display_context".equals(object.get("property").getAsString());
                if (contextSelect && object.has("cases")) {
                    for (JsonElement entry : object.getAsJsonArray("cases")) {
                        JsonObject option = entry.getAsJsonObject();
                        if (option.has("when") && matches(option.get("when"), "fixed")) return resolve(option.get("model"));
                    }
                }
                return resolve(object.get("fallback"));
            }
            case "minecraft:range_dispatch": {
                String fallback = resolve(object.get("fallback"));
                if (fallback != null) return fallback;
                if (object.has("entries") && !object.getAsJsonArray("entries").isEmpty()) {
                    return resolve(object.getAsJsonArray("entries").get(0).getAsJsonObject().get("model"));
                }
                return null;
            }
            case "minecraft:composite":
                if (object.has("models") && !object.getAsJsonArray("models").isEmpty()) {
                    return resolve(object.getAsJsonArray("models").get(0));
                }
                return null;
            default:
                return null;
        }
    }

    private static boolean matches(JsonElement when, String value) {
        if (when.isJsonArray()) {
            for (JsonElement entry : when.getAsJsonArray()) {
                if (value.equals(entry.getAsString())) return true;
            }
            return false;
        }
        return when.isJsonPrimitive() && value.equals(when.getAsString());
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
