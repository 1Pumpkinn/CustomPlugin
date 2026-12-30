package net.rose.customplugin.weapon.mimic;

import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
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
 * F on a player turns the wand into their last used weapon for a minute ({@link MimicListener}).
 *
 * <p>The copy is a real weapon item tagged with its expiry, owner and original wand.
 */
public final class MimicWand extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xB45CFF);

    /** One heart, for the wand and copies. */
    private static final double MELEE_DAMAGE = 2.0;
    /** Wand attack speed; copies use their weapon's. */
    private static final double MELEE_SPEED = 0.8;
    private static final double BASE_SWING_SPEED = 4.0; // base player attack speed

    private final JavaPlugin plugin;
    private final NamespacedKey formUntil;
    private final NamespacedKey formOwner;
    private final NamespacedKey formWand;

    public MimicWand(JavaPlugin plugin) {
        super(plugin, "mimic", "mimic_wand", "Mimic Wand", COLOR, Material.FLINT);
        this.plugin = plugin;
        this.formUntil = new NamespacedKey(plugin, "mimic_form_until");
        this.formOwner = new NamespacedKey(plugin, "mimic_form_owner");
        this.formWand = new NamespacedKey(plugin, "mimic_form_wand");
    }

    @Override
    public List<Ability> abilities() {
        return List.of(

                Ability.offhand("Look at a player to copy the weapon of the last ability they used"),
                Ability.of("Sneak + Offhand", "copies the weapon they are holding instead"));

    }

    @Override
    public Listener createListener(WeaponContext context) {
        MimicListener listener = new MimicListener(context, this);
        context.onDisable(listener::shutdown);
        return listener;
    }

    /** Never stacks; weak, slow melee. */
    @Override
    protected void customizeMeta(ItemMeta meta) {
        meta.setMaxStackSize(1);
        applyMelee(meta, MELEE_DAMAGE, MELEE_SPEED);
    }

    @Override
    protected boolean maxEnchanted() {
        return false;
    }

    /** Can't copy itself. */
    @Override
    public boolean mimickable() {
        return false;
    }

    /** Expiry tag (LONG). The weapon limit counts tagged items as the wand. */
    public NamespacedKey formKey() {
        return formUntil;
    }

    /** Creates a copy of {@code target} valid until {@code until} ms, storing the wand inside. */
    public ItemStack makeForm(CustomWeapon target, Player owner, ItemStack wand, long until) {
        ItemStack form = target.create();
        ItemMeta meta = form.getItemMeta();
        // read before applyMelee replaces material defaults
        applyMelee(meta, MELEE_DAMAGE, swingSpeed(form.getType(), meta));
        PersistentDataContainer data = meta.getPersistentDataContainer();
        data.set(formUntil, PersistentDataType.LONG, until);
        data.set(formOwner, PersistentDataType.STRING, owner.getUniqueId().toString());
        data.set(formWand, PersistentDataType.BYTE_ARRAY, wand.serializeAsBytes());
        form.setItemMeta(meta);
        return form;
    }

    /** Attack speed from modifiers or material. */
    private static double swingSpeed(Material material, ItemMeta meta) {
        var modifiers = meta.hasAttributeModifiers()
                ? meta.getAttributeModifiers()
                : material.getDefaultAttributeModifiers(EquipmentSlot.HAND);
        double speed = BASE_SWING_SPEED;
        for (AttributeModifier modifier : modifiers.get(Attribute.ATTACK_SPEED)) speed += modifier.getAmount();
        return speed;
    }

    /** Whether the stack is a copy. Null safe. */
    public boolean isForm(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasItemMeta()) return false;
        return stack.getItemMeta().getPersistentDataContainer().has(formUntil, PersistentDataType.LONG);
    }

    /** Expiry in ms, or 0. */
    public long until(ItemStack form) {
        if (!isForm(form)) return 0L;
        Long until = form.getItemMeta().getPersistentDataContainer().get(formUntil, PersistentDataType.LONG);
        return until == null ? 0L : until;
    }

    /** Copy owner, or null. */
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

    /** The stored wand, or a new one if unreadable. */
    public ItemStack wandOf(ItemStack form) {
        byte[] bytes = form.hasItemMeta()
                ? form.getItemMeta().getPersistentDataContainer().get(formWand, PersistentDataType.BYTE_ARRAY)
                : null;
        if (bytes != null) {
            try {
                ItemStack wand = ItemStack.deserializeBytes(bytes);
                if (!wand.isEmpty()) return wand;
            } catch (RuntimeException ignored) {
                // use a fresh wand
            }
        }
        return create();
    }
}
