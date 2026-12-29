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
 * Base class for a custom weapon. Describe the weapon here and {@link WeaponManager#register} does the rest:
 * the /weapon command, the shop, the weapon limit, death messages for carried weapons, the dropped-item beacon,
 * lore refreshing, and the {@code weapons.<id>} entry in weapons.yml.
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
 * See docs/ADDING_A_WEAPON.md for the full checklist (including the resource pack files).
 */
public abstract class CustomWeapon {

    /** Every player swings with 1 damage and 4 attacks per second before the item's modifiers; melee values are totals, so these come off. */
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
    private double fishingWeight;
    private boolean carriedOver = true;
    private ShopCategory shopCategory = ShopCategory.WEAPON;

    /**
     * @param id          the /weapon name and the key under {@code weapons:} in weapons.yml, lower case, no spaces
     * @param keyName     the item's persistent-data tag AND its resource pack model name
     *                    ({@code customplugin:<keyName>}, i.e. assets/customplugin/items/&lt;keyName&gt;.json)
     * @param displayName the name shown on the item and in messages
     * @param color       the weapon's signature color
     * @param material    the vanilla item it is built on (it decides how the item behaves: bow, sword, ...)
     */
    protected CustomWeapon(JavaPlugin plugin, String id, String keyName, String displayName, TextColor color,
                           Material material) {
        this.id = id;
        this.displayName = displayName;
        this.color = color;
        this.material = material;
        this.key = new NamespacedKey(plugin, keyName);
    }

    /** The lore lines, in order. */
    public abstract List<Ability> abilities();

    /**
     * The listener that implements the abilities, or null if the weapon has none (a plain stat stick).
     * Called once, when the weapon is registered. Extend {@link AbilityListener} to skip the boilerplate.
     */
    @Nullable
    public Listener createListener(WeaponContext context) {
        return null;
    }

    /**
     * Tier written to weapons.yml when it has no tier for this weapon. The code is where a weapon's defaults live: weapons.yml
     * starts as a copy of them, and whatever the server owner changes there wins from then on.
     */
    public final int defaultTier() {
        return tier;
    }

    /** Sets the tier, see {@link #defaultTier()}. Returns the weapon, so it can be chained into {@code register}. */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T tier(int tier) {
        this.tier = tier;
        return (T) this;
    }

    /**
     * Weapon points written to weapons.yml when it has none for this weapon. -1 (the default) writes nothing, so the weapon
     * costs what its tier costs ({@code weapon-limit.tier-points}); return a number for a weapon that costs something else
     * (armor pieces).
     */
    public final int defaultPoints() {
        return points;
    }

    /** Sets the weapon points, see {@link #defaultPoints()}. Returns the weapon, so it can be chained into {@code register}. */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T points(int points) {
        this.points = points;
        return (T) this;
    }

    /** Which shop sells this: the weapon shop (default) or the armor shop. Armor is never in the weapon shop. */
    public final ShopCategory shopCategory() {
        return shopCategory;
    }

    /** Sets which shop sells this, see {@link #shopCategory()}. Returns the weapon, so it can be chained into {@code register}. */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T shopCategory(ShopCategory category) {
        this.shopCategory = category;
        return (T) this;
    }

    /** Sells this in the armor shop instead of the weapon shop. Returns the weapon, so it can be chained into {@code register}. */
    public final <T extends CustomWeapon> T armor() {
        return shopCategory(ShopCategory.ARMOR);
    }

    /**
     * Whether the shop lists this weapon. A weapon the shop does not list (seasonal weapons) is still given out by
     * /weapon and, unless it is {@link #isLimited()}, can be a random reward.
     */
    public final boolean isSoldInShop() {
        return soldInShop;
    }

    /** Sets whether the shop lists this weapon, see {@link #isSoldInShop()}. Returns the weapon, so it can be chained into {@code register}. */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T soldInShop(boolean sold) {
        this.soldInShop = sold;
        return (T) this;
    }

    /** Keeps this out of the shop, see {@link #isSoldInShop()}. Returns the weapon, so it can be chained into {@code register}. */
    public final <T extends CustomWeapon> T notInShop() {
        return soldInShop(false);
    }

    /**
     * Whether this weapon is limited: only handed out by something that names it directly (the advent calendar, a
     * contract that says {@code weapon:<id>}, /weapon). Random pools never pick it: not the "random tier N weapon"
     * rewards of events and contracts, nor fishing. Set it where the weapon is registered:
     * {@code weapons.register(new SantaHat(this).limited())}.
     */
    public final boolean isLimited() {
        return limited;
    }

    /** Marks this weapon as limited, see {@link #isLimited()}. Returns the weapon, so it can be chained into {@code register}. */
    public final <T extends CustomWeapon> T limited() {
        return limited(true);
    }

    /** Sets whether this weapon is limited, see {@link #isLimited()}. Returns the weapon, so it can be chained into {@code register}. */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T limited(boolean limited) {
        this.limited = limited;
        return (T) this;
    }

    /**
     * Whether a reward that names this weapon ({@code weapon:<id>} in a contract, a {@code weapon} entry in event loot)
     * may hand it out. A weapon that does not allow it, is also {@link #isLimited()} and not {@link #isSoldInShop()} can
     * only come from /weapon or the advent calendar.
     */
    public final boolean allowsNamedRewards() {
        return namedRewards;
    }

    /** Sets whether a reward that names this weapon may hand it out, see {@link #allowsNamedRewards()}. Returns the weapon, so it can be chained into {@code register}. */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T namedRewards(boolean allowed) {
        this.namedRewards = allowed;
        return (T) this;
    }

    /** Stops named rewards from handing this out, see {@link #allowsNamedRewards()}. Returns the weapon, so it can be chained into {@code register}. */
    public final <T extends CustomWeapon> T noNamedRewards() {
        return namedRewards(false);
    }

    /** The weight this has in the default fishing loot table, 0 if it is not in it. */
    /** Whether the season carryover keeps this weapon: limited, and not marked {@link #notCarriedOver()}. */
    public final boolean isCarriedOver() {
        return isLimited() && carriedOver;
    }

    /** Keeps a limited weapon out of the season carryover. Returns the weapon, so it can be chained into {@code register}. */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T notCarriedOver() {
        this.carriedOver = false;
        return (T) this;
    }

    public final double fishingWeight() {
        return fishingWeight;
    }

    /**
     * Puts this in the fishing loot table (fishing-loot.yml) with this weight. It is added once, also to a table that
     * already exists; after that the server owner's changes (or removal) with /fishLootable stand. Returns the weapon,
     * so it can be chained into {@code register}.
     */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T fishable(double weight) {
        this.fishingWeight = weight;
        return (T) this;
    }

    /** Shop price in kill tokens written to weapons.yml when it has no price for this weapon. */
    public final int defaultPrice() {
        return price;
    }

    /** Sets the shop price, see {@link #defaultPrice()}. Returns the weapon, so it can be chained into {@code register}. */
    @SuppressWarnings("unchecked")
    public final <T extends CustomWeapon> T price(int price) {
        this.price = price;
        return (T) this;
    }

    /**
     * Death messages for players killed by this weapon's abilities, one picked at random. They use the placeholders
     * {@code <victim>}, {@code <killer>} and {@code <weapon>}. Right before an ability deals its killing blow, call
     * {@link AbilityListener#markDeath(org.bukkit.entity.LivingEntity, org.bukkit.entity.Player)} (or
     * {@code deaths.mark(victim, killer, this)}); assist kills made some other way with
     * {@code deaths.mark(victim, killer, partyWeapon)}. Empty (the default) means the generic "killed by X using Y"
     * message.
     */
    public List<String> deathMessages() {
        return List.of();
    }

    /**
     * Whether the Mimic Wand can turn into this weapon. Armor is not copied (it is worn, not used), and a weapon that
     * is used up or keeps progress on the player should return false too.
     */
    public boolean mimickable() {
        return shopCategory() != ShopCategory.ARMOR;
    }

    /** Whether new copies come fully enchanted, like every other weapon. */
    protected boolean maxEnchanted() {
        return true;
    }

    /** Enchantments (by key, e.g. {@code "fire_aspect"}) the automatic max enchants leave off this weapon. */
    protected Set<String> skippedEnchants() {
        return Set.of();
    }

    /**
     * Removes the enchantments {@link #skippedEnchants()} leaves off from a weapon that was made before they were
     * skipped (e.g. fire aspect on a mace), and Lunge and Flame, which no weapon has. Returns true if anything was
     * removed.
     */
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

    /** Enchantments (by key) that go on at a set level instead of their maximum, e.g. {@code Map.of("wind_burst", 1)}. */
    protected Map<String, Integer> enchantLevels() {
        return Map.of();
    }

    /** Last chance to change the item's meta (attributes, flags, unbreakable...) before it is finished. */
    protected void customizeMeta(ItemMeta meta) {
    }

    /**
     * The durability of the item, for armor that should wear down and break. null (the default) keeps the weapon
     * unbreakable.
     */
    protected Integer maxDurability() {
        return null;
    }

    /**
     * Total melee damage with the weapon in hand, the player's own 1 included: a netherite axe is 10, a sword 7.
     * 0 (the default) keeps the damage of the base item it is built on. Set {@link #attackSpeed()} as well.
     */
    protected double meleeDamage() {
        return 0;
    }

    /** Attacks per second: a netherite sword is 1.6, a netherite axe 1.0. 0 (the default) keeps the base item's speed. */
    protected double attackSpeed() {
        return 0;
    }

    /**
     * Sets how hard and how fast the weapon swings, replacing whatever the base item had (a trident's damage, a bow's
     * speed, ...). {@code damage} is the whole hit, the player's base 1 included; {@code speed} is attacks per second.
     * Either can be 0 to leave that one alone.
     *
     * <p>{@link #create} calls this with {@link #meleeDamage()} and {@link #attackSpeed()}, so most weapons only need
     * those two. Call it yourself from {@link #customizeMeta} for anything less usual (or on a meta you build by hand, the
     * Mimic Wand does this for its copies). Both modifiers are keyed to the weapon, so changing the numbers later
     * reaches weapons players already hold.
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

    /** Runs once the item is complete: for what the meta can't reach (data components such as the jukebox one). */
    protected void finishItem(ItemStack item) {
    }

    /**
     * Version of what a new copy gets beyond its lore and attributes (the max enchants and whatever {@link #finishItem}
     * sets). Raise it when that changes and every older copy is brought up to date once, as its owner joins or picks
     * it up (see {@link #upgrade}). 0 (the default) never upgrades.
     */
    protected int upgradeVersion() {
        return 0;
    }

    /** The data components an older copy lacks (what {@link #finishItem} sets on new ones). */
    protected void upgradeComponents(ItemStack stack) {
    }

    /**
     * Brings a copy made by an older version up to date, once per {@link #upgradeVersion()}: it gets the max
     * enchantments it is missing or has at a lower level (never one that conflicts with an enchantment it already
     * has, and nothing is ever lowered or removed) and the components from {@link #upgradeComponents}. Returns true
     * if the stack was changed.
     */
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

    /**
     * Called from the plugin's onDisable: end anything the weapon has running (displays, tasks, state). For helpers made in
     * {@link #createListener}, register {@link WeaponContext#onDisable} there instead; override this for the rest.
     */
    public void onDisable() {
    }

    /** A fresh copy of the weapon. */
    public final ItemStack create() {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(displayName, color).decoration(TextDecoration.ITALIC, false));
        // Passives always go below the abilities (stable: everything else keeps the order the weapon listed it in).
        meta.lore(abilities().stream()
                .sorted(Comparator.comparing(ability -> Ability.PASSIVE.equals(ability.trigger())))
                .map(ability -> ability.toLore(color)).toList());
        meta.setItemModel(key); // resource pack model: customplugin:<keyName>
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        meta.setUnbreakable(true); // every weapon never breaks (customizeMeta() can still change it)
        applyMelee(meta, meleeDamage(), attackSpeed()); // the weapon's own numbers, if it set any
        customizeMeta(meta);
        Integer durability = maxDurability();
        if (durability != null) {
            meta.setUnbreakable(false);
            if (meta instanceof Damageable damageable) damageable.setMaxDamage(durability);
        }
        item.setItemMeta(meta);
        if (maxEnchanted()) MaxEnchants.apply(item, skippedEnchants(), enchantLevels()); // weapons always come fully enchanted
        finishItem(item);
        return item;
    }

    /**
     * Whether the stack is this weapon. Safe to call with null or air. The type is checked first because some
     * weapons are asked about every tick for every online player, and getItemMeta() copies the meta.
     */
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

    /** The vanilla item the weapon is built on. */
    public final Material baseMaterial() {
        return material;
    }
}
