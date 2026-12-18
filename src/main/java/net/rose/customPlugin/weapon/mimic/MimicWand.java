package net.rose.customPlugin.weapon.mimic;

import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.UUID;

/**
 * The Mimic Wand. F while looking at a player turns the wand into a copy of the weapon whose ability that player primed or used last,
 * with all of its abilities and passives, for a minute; then it turns back (see {@link MimicListener}).
 *
 * <p>The copy is a real, freshly made copy of that weapon, so every ability and passive of it works with no extra
 * code. It carries three tags that this class owns: when it runs out, who it belongs to, and the wand it replaced
 * (so the very same wand comes back).
 */
public final class MimicWand extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xB45CFF);

    /** Melee damage of the wand and of every copy: 2 (one heart), weaker than any real weapon. */
    private static final double MELEE_DAMAGE = 2.0;
    /** The wand's own attacks per second. A copy swings at the speed of the weapon it copies. */
    private static final double MELEE_SPEED = 0.8;
    private static final double BASE_SWING_SPEED = 4.0; // a player's attacks per second with no modifiers

    private final JavaPlugin plugin;
    private final NamespacedKey formUntil;
    private final NamespacedKey formOwner;
    private final NamespacedKey formWand;
    private MimicListener listener;

    public MimicWand(JavaPlugin plugin) {
        super(plugin, "mimic", "mimic_wand", "Mimic Wand", COLOR, Material.STICK);
        this.plugin = plugin;
        this.formUntil = new NamespacedKey(plugin, "mimic_form_until");
        this.formOwner = new NamespacedKey(plugin, "mimic_form_owner");
        this.formWand = new NamespacedKey(plugin, "mimic_form_wand");
    }

    @Override
    public List<Ability> abilities() {
        return List.of(Ability.offhand(
                "Look at a player to copy the weapon of the last ability they primed or used, with its abilities "
                        + "and passives, for 1 minute. Does nothing if they no longer have that weapon"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        this.listener = new MimicListener(context, this);
        return listener;
    }

    /** A stick would stack; the wand never does. Its melee hits are weak and slow. */
    @Override
    protected void customizeMeta(ItemMeta meta) {
        meta.setMaxStackSize(1);
        applyMelee(meta, MELEE_DAMAGE, MELEE_SPEED);
    }

    @Override
    protected boolean maxEnchanted() {
        return false;
    }

    /** The wand copies other weapons; copying a copy of itself would do nothing. */
    @Override
    public boolean mimickable() {
        return false;
    }

    @Override
    public void onDisable() {
        if (listener != null) listener.shutdown();
    }

    @Override
    public int defaultTier() {
        return 1;
    }

    @Override
    public int defaultPrice() {
        return 64;
    }

    // ------------------------------------------------------------------ The copy

    /** The tag every copy carries (a LONG: when it runs out). The weapon limit counts anything with it as this wand. */
    public NamespacedKey formKey() {
        return formUntil;
    }

    /**
     * A new copy of {@code target} for {@code owner}, good until {@code until} (milliseconds). The wand it replaces is
     * stored in it, so {@link #wandOf} gives that same wand back.
     */
    public ItemStack makeForm(CustomWeapon target, Player owner, ItemStack wand, long until) {
        ItemStack form = target.create();
        ItemMeta meta = form.getItemMeta();
        // Read before applyMelee: once an item has any modifier of its own, its material's defaults stop applying.
        applyMelee(meta, MELEE_DAMAGE, swingSpeed(form.getType(), meta));
        PersistentDataContainer data = meta.getPersistentDataContainer();
        data.set(formUntil, PersistentDataType.LONG, until);
        data.set(formOwner, PersistentDataType.STRING, owner.getUniqueId().toString());
        data.set(formWand, PersistentDataType.BYTE_ARRAY, wand.serializeAsBytes());
        form.setItemMeta(meta);
        return form;
    }

    /** Attacks per second of the item: from its own modifiers, or from its material's when it has none. */
    private static double swingSpeed(Material material, ItemMeta meta) {
        var modifiers = meta.hasAttributeModifiers()
                ? meta.getAttributeModifiers()
                : material.getDefaultAttributeModifiers(EquipmentSlot.HAND);
        double speed = BASE_SWING_SPEED;
        for (AttributeModifier modifier : modifiers.get(Attribute.ATTACK_SPEED)) speed += modifier.getAmount();
        return speed;
    }

    /** Whether the stack is a copy made by a wand. Safe to call with null or air. */
    public boolean isForm(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasItemMeta()) return false;
        return stack.getItemMeta().getPersistentDataContainer().has(formUntil, PersistentDataType.LONG);
    }

    /** When the copy runs out (milliseconds), or 0 if it is not a copy. */
    public long until(ItemStack form) {
        if (!isForm(form)) return 0L;
        Long until = form.getItemMeta().getPersistentDataContainer().get(formUntil, PersistentDataType.LONG);
        return until == null ? 0L : until;
    }

    /** Whose copy it is, or null if it is not one. */
    public UUID owner(ItemStack form) {
        if (!isForm(form)) return null;
        String id = form.getItemMeta().getPersistentDataContainer().get(formOwner, PersistentDataType.STRING);
        if (id == null) return null;
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The wand the copy replaced (a fresh wand if that one can't be read back). */
    public ItemStack wandOf(ItemStack form) {
        byte[] bytes = form.hasItemMeta()
                ? form.getItemMeta().getPersistentDataContainer().get(formWand, PersistentDataType.BYTE_ARRAY)
                : null;
        if (bytes != null) {
            try {
                ItemStack wand = ItemStack.deserializeBytes(bytes);
                if (!wand.isEmpty()) return wand;
            } catch (RuntimeException ignored) {
                // fall through to a fresh wand
            }
        }
        return create();
    }
}
