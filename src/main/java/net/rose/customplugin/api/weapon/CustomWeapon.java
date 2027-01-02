package net.rose.customplugin.api.weapon;

import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.ShopCategory;
import net.rose.customplugin.api.enchant.MaxEnchants;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.Listener;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Base class for weapons. {@link WeaponManager#register} wires up commands, shop, limit, death messages, beacon,
 * lore and weapons.yml.
 *
 * <pre>
 * public final class MyBow extends CustomWeapon {
 *     public MyBow(JavaPlugin plugin) {
 *         super(plugin, "mybow", "my_bow", "My Bow", NamedTextColor.GREEN, Material.BOW);
 *     }
 *     public List&lt;Ability&gt; abilities() { return List.of(Ability.offhand("Does a thing")); }
 *     public Listener createListener(WeaponContext ctx) { return new MyBowListener(ctx, this); }
 * }
 * // in net.rose.customplugin.CustomPlugin.onEnable:  weapons.register(new MyBow(this));
 * </pre>
 *
 * See docs/ADDING_A_WEAPON.md for the full checklist.
 */
public abstract class CustomWeapon {

    /** Player base damage, subtracted from melee totals. */
    private static final double BASE_ATTACK_DAMAGE = 1.0;
    private static final double BASE_ATTACK_SPEED = 4.0;

    private final String id;
    private final String displayName;
    private final TextColor color;
    private final Material material;
    private final NamespacedKey key;
    private boolean limited;
    private int tier = 2;
    private int price = 32;
    private int points = -1;
    private boolean soldInShop = true;
    private boolean namedRewards = true;
    private boolean eventDrops = true;
    private double fishingWeight;
    private boolean carriedOver = true;
    private ShopCategory shopCategory = ShopCategory.WEAPON;

    /**
     * @param id          /weapon name and weapons.yml key
     * @param keyName     item tag and model name (customplugin:&lt;keyName&gt;)
     * @param displayName shown name
     * @param color       signature color
     * @param material    base item
     */
    protected CustomWeapon(JavaPlugin plugin, String id, String keyName, String displayName, TextColor color,
                           Material material) {
        this.id = id;
        this.displayName = displayName;
        this.color = color;
        this.material = material;
        this.key = new NamespacedKey(plugin, keyName);
    }

    /** Lore lines. */
    public abstract List<Ability> abilities();

    /** Ability listener, or null. Called once. Usually extends {@link AbilityListener}. */
    @Nullable
    public Listener createListener(WeaponContext context) {
        return null;
    }

    /** Default tier; weapons.yml overrides. */
    public final int defaultTier() {
        return tier;
    }

    /** Sets the tier. Returns this for chaining. */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T tier(int tier) {
        this.tier = tier;
        return (T) this;
    }

    /** Default points; -1 uses tier points (override for e.g. armor). */
    public final int defaultPoints() {
        return points;
    }

    /** Sets points. Returns this for chaining. */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T points(int points) {
        this.points = points;
        return (T) this;
    }

    /** Which shop sells this. */
    public final ShopCategory shopCategory() {
        return shopCategory;
    }

    /** Sets the shop. Returns this for chaining. */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T shopCategory(ShopCategory category) {
        this.shopCategory = category;
        return (T) this;
    }

    /** Sells in the armor shop. Returns this for chaining. */
    public final <T extends CustomWeapon> T armor() {
        return shopCategory(ShopCategory.ARMOR);
    }

    /** Whether the shop lists it. Unlisted weapons can still be rewards unless limited. */
    public final boolean isSoldInShop() {
        return soldInShop;
    }

    /** Sets whether it's sold. Returns this for chaining. */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T soldInShop(boolean sold) {
        this.soldInShop = sold;
        return (T) this;
    }

    /** Removes from the shop. Returns this for chaining. */
    public final <T extends CustomWeapon> T notInShop() {
        return soldInShop(false);
    }

    /** Limited: never in random rewards or fishing; only direct sources. */
    public final boolean isLimited() {
        return limited;
    }

    /** Marks limited. Returns this for chaining. */
    public final <T extends CustomWeapon> T limited() {
        return limited(true);
    }

    /** Sets limited. Returns this for chaining. */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T limited(boolean limited) {
        this.limited = limited;
        return (T) this;
    }

    /** Whether rewards naming it ({@code weapon:<id>}) may give it. */
    public final boolean allowsNamedRewards() {
        return namedRewards;
    }

    /** Sets named rewards. Returns this for chaining. */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T namedRewards(boolean allowed) {
        this.namedRewards = allowed;
        return (T) this;
    }

    /** Blocks named rewards. Returns this for chaining. */
    public final <T extends CustomWeapon> T noNamedRewards() {
        return namedRewards(false);
    }

    /** Whether supply drops and capture points may give it. */
    public final boolean allowsEventDrops() {
        return eventDrops;
    }

    /** Keeps it out of supply drops and capture points. Returns this for chaining. */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T noEventDrops() {
        this.eventDrops = false;
        return (T) this;
    }

    /** Limited and kept by season carryover. */
    public final boolean isCarriedOver() {
        return isLimited() && carriedOver;
    }

    /** Excludes from carryover. Returns this for chaining. */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T notCarriedOver() {
        this.carriedOver = false;
        return (T) this;
    }

    /** Default fishing loot weight, 0 if not fishable. */
    public final double fishingWeight() {
        return fishingWeight;
    }

    /** Adds to the default fishing loot with this weight (once; owner edits stick). Returns this for chaining. */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T fishable(double weight) {
        this.fishingWeight = weight;
        return (T) this;
    }

    /** Default shop price in kill tokens. */
    public final int defaultPrice() {
        return price;
    }

    /** Sets price. Returns this for chaining. */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T price(int price) {
        this.price = price;
        return (T) this;
    }

    /**
     * Ability death messages using {@code <victim>}, {@code <killer>}, {@code <weapon>}. Call
     * {@link AbilityListener#markDeath(org.bukkit.entity.LivingEntity, org.bukkit.entity.Player)} or
     * {@code deaths.mark(...)} before the killing blow. Empty = generic message.
     */
    public List<String> deathMessages() {
        return List.of();
    }

    /** False for armor, consumables, or weapons that store progress. */
    public boolean mimickable() {
        return shopCategory() != ShopCategory.ARMOR;
    }

    /** Whether it has an ability cooldown. Decides if the forge can roll Reduced Time on it. */
    public boolean hasCooldown() {
        return true;
    }

    /** Whether new copies are max enchanted. */
    protected boolean maxEnchanted() {
        return true;
    }

    /** Enchantment keys to leave off. */
    protected Set<String> skippedEnchants() {
        return Set.of();
    }

    /** Removes skipped enchants (plus Lunge and Flame) from old copies. True if changed. */
    public final boolean stripSkippedEnchants(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        Set<String> skipped = new HashSet<>(skippedEnchants());
        skipped.add("lunge");
        skipped.add("flame");

        boolean changed = false;
        for (Enchantment enchantment : new ArrayList<>(stack.getEnchantments().keySet())) {
            if (skipped.contains(enchantment.getKey().getKey())) {
                stack.removeEnchantment(enchantment);
                changed = true;
            }
        }
        return changed;
    }

    /** Enchantments capped at a set level. */
    protected Map<String, Integer> enchantLevels() {
        return Map.of();
    }

    /** Final meta changes. */
    protected void customizeMeta(ItemMeta meta) {
    }

    /** Durability, or null for unbreakable. */
    protected Integer maxDurability() {
        return null;
    }

    /** Total melee damage including the base 1 (netherite axe 10, sword 7). 0 keeps the base item's. */
    protected double meleeDamage() {
        return 0;
    }

    /** Attacks per second (sword 1.6, axe 1.0). 0 keeps the base item's. */
    protected double attackSpeed() {
        return 0;
    }

    /**
     * Replaces damage (total, including base 1) and attack speed; 0 leaves one unchanged. {@link #create} calls it;
     * call from {@link #customizeMeta} only for unusual cases.
     */
    protected final void applyMelee(ItemMeta meta, double damage, double speed) {
        if (damage > 0) {
            meta.removeAttributeModifier(Attribute.ATTACK_DAMAGE);
            meta.addAttributeModifier(Attribute.ATTACK_DAMAGE, new AttributeModifier(
                    new NamespacedKey(key.getNamespace(), key.getKey() + "_damage"), damage - BASE_ATTACK_DAMAGE,
                    AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        }
        if (speed > 0) {
            meta.removeAttributeModifier(Attribute.ATTACK_SPEED);
            meta.addAttributeModifier(Attribute.ATTACK_SPEED, new AttributeModifier(
                    new NamespacedKey(key.getNamespace(), key.getKey() + "_speed"), speed - BASE_ATTACK_SPEED,
                    AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        }
    }

    /** For data components, which meta can't set. */
    protected void finishItem(ItemStack item) {
    }

    /** Raise to upgrade old copies once. 0 = never. */
    protected int upgradeVersion() {
        return 0;
    }

    /** Components old copies lack. */
    protected void upgradeComponents(ItemStack stack) {
    }

    /** Upgrades an old copy (adds enchants and components, never lowers). True if changed. */
    public final boolean upgrade(ItemStack stack) {
        int version = upgradeVersion();
        if (version <= 0 || stack == null || stack.isEmpty() || !stack.hasItemMeta()) return false;

        NamespacedKey marker = NamespacedKey.fromString(key.getNamespace() + ":" + key.getKey() + "_upgrade");
        if (marker == null) return false;
        ItemMeta meta = stack.getItemMeta();
        PersistentDataContainer data = meta.getPersistentDataContainer();
        Integer done = data.get(marker, PersistentDataType.INTEGER);
        if (done != null && done >= version) return false;
        data.set(marker, PersistentDataType.INTEGER, version);
        stack.setItemMeta(meta);

        if (maxEnchanted()) {
            ItemStack fresh = new ItemStack(material);
            MaxEnchants.apply(fresh, skippedEnchants(), enchantLevels());
            for (Map.Entry<Enchantment, Integer> wanted : fresh.getEnchantments().entrySet()) {
                Enchantment enchantment = wanted.getKey();
                if (stack.getEnchantmentLevel(enchantment) >= wanted.getValue()) continue;
                boolean conflicts = false;
                for (Enchantment has : stack.getEnchantments().keySet()) {
                    if (!has.equals(enchantment) && enchantment.conflictsWith(has)) {
                        conflicts = true;
                        break;
                    }
                }
                if (!conflicts) stack.addUnsafeEnchantment(enchantment, wanted.getValue());
            }
            ItemMeta after = stack.getItemMeta();
            after.setEnchantmentGlintOverride(false);
            stack.setItemMeta(after);
        }
        upgradeComponents(stack);
        return true;
    }

    /** Cleanup on disable. Helpers from {@link #createListener} should use {@link WeaponContext#onDisable}. */
    public void onDisable() {
    }

    /** New copy. */
    public final ItemStack create() {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(displayName, color).decoration(TextDecoration.ITALIC, false));
        // passives sort last
        meta.lore(abilities().stream()
                .sorted(Comparator.comparing(ability -> Ability.PASSIVE.equals(ability.trigger())))
                .map(ability -> ability.toLore(color)).toList());
        meta.setItemModel(key); // model customplugin:<keyName>
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        meta.setUnbreakable(true); // unbreakable by default
        applyMelee(meta, meleeDamage(), attackSpeed()); // custom melee stats
        customizeMeta(meta);
        Integer durability = maxDurability();
        if (durability != null) {
            meta.setUnbreakable(false);
            if (meta instanceof Damageable damageable) damageable.setMaxDamage(durability);
        }
        item.setItemMeta(meta);
        if (maxEnchanted()) MaxEnchants.apply(item, skippedEnchants(), enchantLevels()); // max enchants
        finishItem(item);
        return item;
    }

    /** Null safe. Checks type first since getItemMeta() copies. */
    public final boolean isWeapon(@Nullable ItemStack item) {
        if (item == null || item.getType() != material || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    public final String id() {
        return id;
    }

    public final String displayName() {
        return displayName;
    }

    public final TextColor color() {
        return color;
    }

    public final NamespacedKey key() {
        return key;
    }

    /** Base item. */
    public final Material baseMaterial() {
        return material;
    }
}
