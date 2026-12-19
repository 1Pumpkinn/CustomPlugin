package net.rose.customPlugin.weapon.turtlearmor;

import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.ShopCategory;
import net.rose.customPlugin.api.WeaponManager;
import net.rose.customPlugin.util.ArmorDurability;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Enchantable;
import io.papermc.paper.datacomponent.item.Equippable;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Turtle Shell armor set. Every piece is a normal custom weapon ({@link CustomWeapon}), so it is in /weapon, the
 * armor shop (48 kill tokens each) and the weapon limit (1 point per piece, 2 for the whole set: see
 * {@code weapon-limit.sets} in config.yml). The helmet is a vanilla turtle shell helmet with its vanilla texture; the
 * other three pieces have their own item textures and wear the {@code customplugin:turtle} equipment model.
 */
public final class TurtleArmor {

    public static final TextColor COLOR = TextColor.color(0x3FA83F);
    public static final Key ASSET_ID = Key.key("customplugin", "turtle");

    /** The leggings trigger when a hit leaves the player below this many hearts. */
    public static final int LOW_HEALTH_HEARTS = 4;
    public static final int TURTLE_SECONDS = 5;
    public static final int TURTLE_COOLDOWN_SECONDS = 120;
    /** Diamond armor's toughness on every piece, and its enchantability (how good an enchanting table roll is). */
    public static final double TOUGHNESS = 2.0;
    public static final int ENCHANTABILITY = 10;
    /** Extra damage, in half hearts, the boots add to melee hits while crawling or swimming. */
    public static final double BOOTS_BONUS_DAMAGE = 1.0;

    public enum Piece {
        HELMET("turtlehelmet", "turtle_helmet", "Turtle Helmet", EquipmentSlot.HEAD, 39, Material.TURTLE_HELMET,
                3, "Helmet", "Immune to suffocation"),
        CHESTPLATE("turtlechestplate", "turtle_chestplate", "Turtle Chestplate", EquipmentSlot.CHEST, 38,
                Material.CHAINMAIL_CHESTPLATE, 8, "Chestplate", "Resistance I and Slowness I"),
        LEGGINGS("turtleleggings", "turtle_leggings", "Turtle Leggings", EquipmentSlot.LEGS, 37,
                Material.CHAINMAIL_LEGGINGS, 6, "Leggings",
                "Falling below " + LOW_HEALTH_HEARTS + " hearts gives Turtle Master IV for " + TURTLE_SECONDS
                        + " seconds (" + TURTLE_COOLDOWN_SECONDS + " second cooldown), without the Slowness if you have the full set"),
        BOOTS("turtleboots", "turtle_boots", "Turtle Boots", EquipmentSlot.FEET, 36, Material.CHAINMAIL_BOOTS,
                3, "Boots", "+1 damage while crawling or swimming");

        private final String id;
        private final String keyName;
        private final String displayName;
        private final EquipmentSlot slot;
        private final int inventorySlot;
        private final Material material;
        private final int defense;
        private final String trigger;
        private final String description;

        Piece(String id, String keyName, String displayName, EquipmentSlot slot, int inventorySlot, Material material,
              int defense, String trigger, String description) {
            this.id = id;
            this.keyName = keyName;
            this.displayName = displayName;
            this.slot = slot;
            this.inventorySlot = inventorySlot;
            this.material = material;
            this.defense = defense;
            this.trigger = trigger;
            this.description = description;
        }

        /** The /weapon name and the key under {@code weapons:} in config.yml. */
        public String id() {
            return id;
        }

        /** Where the piece sits in a player's inventory when worn (36 boots, 37 leggings, 38 chestplate, 39 helmet). */
        public int inventorySlot() {
            return inventorySlot;
        }
    }

    private final Map<Piece, CustomWeapon> weapons = new EnumMap<>(Piece.class);

    public TurtleArmor(JavaPlugin plugin) {
        for (Piece piece : Piece.values()) {
            weapons.put(piece, new PieceWeapon(plugin, piece));
        }
    }

    /** Registers the four pieces (/weapon, shop, weapon limit, config entries, lore refresh). */
    public void register(WeaponManager manager) {
        for (Piece piece : Piece.values()) {
            manager.register(weapons.get(piece));
        }
    }

    public boolean isPiece(ItemStack stack, Piece piece) {
        return weapons.get(piece).isWeapon(stack);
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

    /** One piece of the set, as a custom weapon. */
    private static final class PieceWeapon extends CustomWeapon {

        private final JavaPlugin plugin;
        private final Piece piece;

        private PieceWeapon(JavaPlugin plugin, Piece piece) {
            super(plugin, piece.id, piece.keyName, piece.displayName, COLOR, piece.material);
            this.plugin = plugin;
            this.piece = piece;
        }

        @Override
        protected Set<String> skippedEnchants() {
            return Set.of("thorns"); // everything else goes on at max; the lore refresh strips Thorns from older pieces
        }

        @Override
        protected Integer maxDurability() {
            return ArmorDurability.forSlot(piece.slot);
        }

        @Override
        protected void customizeMeta(ItemMeta meta) {
            // Setting any attribute modifier replaces the base item's own, so diamond armor's are given in full.
            EquipmentSlotGroup group = switch (piece) {
                case HELMET -> EquipmentSlotGroup.HEAD;
                case CHESTPLATE -> EquipmentSlotGroup.CHEST;
                case LEGGINGS -> EquipmentSlotGroup.LEGS;
                case BOOTS -> EquipmentSlotGroup.FEET;
            };
            meta.addAttributeModifier(Attribute.ARMOR, new AttributeModifier(
                    new NamespacedKey(plugin, piece.keyName + "_armor"), piece.defense,
                    AttributeModifier.Operation.ADD_NUMBER, group));
            meta.addAttributeModifier(Attribute.ARMOR_TOUGHNESS, new AttributeModifier(
                    new NamespacedKey(plugin, piece.keyName + "_toughness"), TOUGHNESS,
                    AttributeModifier.Operation.ADD_NUMBER, group));
        }

        @Override
        public List<Ability> abilities() {
            return List.of(
                    Ability.of(piece.trigger, piece.description),
                    Ability.of("Full set", "No Slowness at all"));
        }

        /** 1: diamond armor's enchantability and the full enchants (Protection IV...) for pieces bought before them. */
        @Override
        protected int upgradeVersion() {
            return 1;
        }

        @Override
        protected void upgradeComponents(ItemStack stack) {
            stack.setData(DataComponentTypes.ENCHANTABLE, Enchantable.enchantable(ENCHANTABILITY));
        }

        @Override
        protected void finishItem(ItemStack item) {
            // Enchantable like diamond armor (table level 10); anvils and /enchant take Protection IV and the rest.
            item.setData(DataComponentTypes.ENCHANTABLE, Enchantable.enchantable(ENCHANTABILITY));
            // The helmet is the vanilla turtle shell helmet and keeps its own worn model; the rest wear the pack's.
            if (piece != Piece.HELMET) {
                item.setData(DataComponentTypes.EQUIPPABLE,
                        Equippable.equippable(piece.slot).assetId(ASSET_ID).build());
            }
        }

        @Override
        public ShopCategory shopCategory() {
            return ShopCategory.ARMOR;
        }

        @Override
        public int defaultTier() {
            return 2;
        }

        @Override
        public int defaultPrice() {
            return 48;
        }

        /** One point per piece (the full set is cheaper, see weapon-limit.sets). */
        @Override
        public int defaultPoints() {
            return 1;
        }
    }
}
