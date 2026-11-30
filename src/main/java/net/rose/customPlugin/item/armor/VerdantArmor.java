package net.rose.customPlugin.item.armor;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Equippable;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customPlugin.api.Ability;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Locale;

/**
 * The Verdant armor set. It is not a weapon: it is not in /weapon, the shop or the weapon limit, and is given with
 * /verdant. Each piece is tagged with its name in persistent data, and wears the {@code customplugin:verdant}
 * equipment model from the resource pack.
 */
public final class VerdantArmor {

    public static final TextColor COLOR = TextColor.color(0x3FA83F);
    public static final Key ASSET_ID = Key.key("customplugin", "verdant");

    /** The leggings trigger when a hit leaves the player below this many hearts. */
    public static final int LOW_HEALTH_HEARTS = 4;
    public static final int TURTLE_SECONDS = 5;
    public static final int TURTLE_COOLDOWN_SECONDS = 120;
    /** Extra damage, in half hearts, the boots add to melee hits while crawling or swimming. */
    public static final double BOOTS_BONUS_DAMAGE = 1.0;

    public enum Piece {
        HELMET("helmet", "Verdant Helmet", EquipmentSlot.HEAD, Material.CHAINMAIL_HELMET,
                "Immune to suffocation"),
        CHESTPLATE("chestplate", "Verdant Chestplate", EquipmentSlot.CHEST, Material.CHAINMAIL_CHESTPLATE,
                "Resistance I and Slowness I"),
        LEGGINGS("leggings", "Verdant Leggings", EquipmentSlot.LEGS, Material.CHAINMAIL_LEGGINGS,
                "Falling below " + LOW_HEALTH_HEARTS + " hearts gives Turtle Master IV for " + TURTLE_SECONDS
                        + " seconds (" + TURTLE_COOLDOWN_SECONDS + " second cooldown)"),
        BOOTS("boots", "Verdant Boots", EquipmentSlot.FEET, Material.CHAINMAIL_BOOTS,
                "+1 damage while crawling or swimming");

        private final String id;
        private final String displayName;
        private final EquipmentSlot slot;
        private final Material material;
        private final String description;

        Piece(String id, String displayName, EquipmentSlot slot, Material material, String description) {
            this.id = id;
            this.displayName = displayName;
            this.slot = slot;
            this.material = material;
            this.description = description;
        }

        public String id() {
            return id;
        }

        public static Piece byId(String id) {
            String wanted = id.toLowerCase(Locale.ROOT);
            for (Piece piece : values()) {
                if (piece.id.equals(wanted)) return piece;
            }
            return null;
        }
    }

    private final NamespacedKey key;

    public VerdantArmor(JavaPlugin plugin) {
        this.key = new NamespacedKey(plugin, "verdant_armor");
    }

    public ItemStack create(Piece piece) {
        ItemStack item = new ItemStack(piece.material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(piece.displayName, COLOR).decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Ability.passive(piece.description).toLore(COLOR),
                Ability.of("Full set", "Resistance I and no Slowness").toLore(COLOR)));
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, piece.id);
        item.setItemMeta(meta);
        item.setData(DataComponentTypes.EQUIPPABLE, Equippable.equippable(piece.slot).assetId(ASSET_ID).build());
        return item;
    }

    public boolean isPiece(ItemStack stack, Piece piece) {
        if (stack == null || stack.getType() != piece.material || !stack.hasItemMeta()) return false;
        return piece.id.equals(stack.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING));
    }

    public boolean isWearing(Player player, Piece piece) {
        return isPiece(player.getInventory().getItem(piece.slot), piece);
    }

    public boolean isWearingSet(Player player) {
        for (Piece piece : Piece.values()) {
            if (!isWearing(player, piece)) return false;
        }
        return true;
    }
}
